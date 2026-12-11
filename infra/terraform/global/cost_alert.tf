data "aws_caller_identity" "current" {}

locals {
  cost_alert_name          = "kiri-cost-alert"
  cost_alert_webhook_param = "/kiri/global/cost-alert/DISCORD_WEBHOOK_URL"
}

resource "aws_sns_topic" "cost_alert" {
  name = local.cost_alert_name
}

data "aws_iam_policy_document" "cost_alert_topic" {
  statement {
    sid = "AllowAccountManage"
    actions = [
      "SNS:GetTopicAttributes",
      "SNS:SetTopicAttributes",
      "SNS:AddPermission",
      "SNS:RemovePermission",
      "SNS:DeleteTopic",
      "SNS:Subscribe",
      "SNS:ListSubscriptionsByTopic",
      "SNS:Publish",
    ]
    resources = [aws_sns_topic.cost_alert.arn]

    principals {
      type        = "AWS"
      identifiers = ["arn:aws:iam::${data.aws_caller_identity.current.account_id}:root"]
    }
  }

  statement {
    sid       = "AllowBudgetsPublish"
    actions   = ["SNS:Publish"]
    resources = [aws_sns_topic.cost_alert.arn]

    principals {
      type        = "Service"
      identifiers = ["budgets.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [data.aws_caller_identity.current.account_id]
    }

    condition {
      test     = "ArnLike"
      variable = "aws:SourceArn"
      values   = ["arn:aws:budgets::${data.aws_caller_identity.current.account_id}:*"]
    }
  }

  statement {
    sid       = "AllowCostAnomalyPublish"
    actions   = ["SNS:Publish"]
    resources = [aws_sns_topic.cost_alert.arn]

    principals {
      type        = "Service"
      identifiers = ["costalerts.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [data.aws_caller_identity.current.account_id]
    }
  }
}

resource "aws_sns_topic_policy" "cost_alert" {
  arn    = aws_sns_topic.cost_alert.arn
  policy = data.aws_iam_policy_document.cost_alert_topic.json
}

resource "aws_ssm_parameter" "cost_alert_webhook" {
  name  = local.cost_alert_webhook_param
  type  = "SecureString"
  value = "CHANGE_ME"

  lifecycle {
    ignore_changes = [value]
  }
}

data "archive_file" "cost_alert" {
  type        = "zip"
  source_dir  = "${path.module}/lambda/cost_alert"
  output_path = "${path.module}/.build/cost_alert.zip"
  excludes    = ["__pycache__"]
}

data "aws_iam_policy_document" "cost_alert_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["lambda.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "cost_alert" {
  name               = local.cost_alert_name
  assume_role_policy = data.aws_iam_policy_document.cost_alert_assume.json
}

data "aws_iam_policy_document" "cost_alert" {
  statement {
    sid = "WriteLogs"
    actions = [
      "logs:CreateLogStream",
      "logs:PutLogEvents",
    ]
    resources = ["${aws_cloudwatch_log_group.cost_alert.arn}:*"]
  }

  statement {
    sid       = "ReadWebhookUrl"
    actions   = ["ssm:GetParameter"]
    resources = [aws_ssm_parameter.cost_alert_webhook.arn]
  }
}

resource "aws_iam_role_policy" "cost_alert" {
  name   = local.cost_alert_name
  role   = aws_iam_role.cost_alert.id
  policy = data.aws_iam_policy_document.cost_alert.json
}

resource "aws_cloudwatch_log_group" "cost_alert" {
  name              = "/aws/lambda/${local.cost_alert_name}"
  retention_in_days = 14
}

resource "aws_lambda_function" "cost_alert" {
  function_name = local.cost_alert_name
  role          = aws_iam_role.cost_alert.arn

  runtime       = "python3.13"
  architectures = ["arm64"]
  handler       = "handler.lambda_handler"
  memory_size   = 128
  timeout       = 10

  filename         = data.archive_file.cost_alert.output_path
  source_code_hash = data.archive_file.cost_alert.output_base64sha256

  environment {
    variables = {
      DISCORD_WEBHOOK_PARAM = aws_ssm_parameter.cost_alert_webhook.name
    }
  }

  logging_config {
    log_format = "Text"
    log_group  = aws_cloudwatch_log_group.cost_alert.name
  }

  depends_on = [aws_iam_role_policy.cost_alert]
}

resource "aws_lambda_permission" "cost_alert_sns" {
  statement_id  = "AllowInvokeFromSns"
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.cost_alert.function_name
  principal     = "sns.amazonaws.com"
  source_arn    = aws_sns_topic.cost_alert.arn
}

resource "aws_sns_topic_subscription" "cost_alert" {
  topic_arn = aws_sns_topic.cost_alert.arn
  protocol  = "lambda"
  endpoint  = aws_lambda_function.cost_alert.arn

  depends_on = [aws_lambda_permission.cost_alert_sns]
}
