resource "aws_budgets_budget" "monthly" {
  name         = "kiri-monthly-budget"
  budget_type  = "COST"
  limit_amount = tostring(var.monthly_budget_usd)
  limit_unit   = "USD"
  time_unit    = "MONTHLY"

  cost_types {
    include_credit = false
  }

  # 같은 계정의 다른 프로젝트 비용을 빼고 Project=kiri 태그가 붙은 비용만 본다.
  # 공인 IPv4처럼 태그가 붙지 않는 비용은 빠진다.
  cost_filter {
    name   = "TagKeyValue"
    values = ["user:Project$kiri"]
  }

  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 50
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = var.alert_emails
    subscriber_sns_topic_arns  = [aws_sns_topic.cost_alert.arn]
  }

  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = var.alert_emails
    subscriber_sns_topic_arns  = [aws_sns_topic.cost_alert.arn]
  }

  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    notification_type          = "FORECASTED"
    subscriber_email_addresses = var.alert_emails
    subscriber_sns_topic_arns  = [aws_sns_topic.cost_alert.arn]
  }

  depends_on = [
    aws_sns_topic_policy.cost_alert,
    aws_sns_topic_subscription.cost_alert,
  ]
}

# Cost Anomaly Detection
# 기본 모니터를 import하여 관리
resource "aws_ce_anomaly_monitor" "services" {
  name              = "Default-Services-Monitor"
  monitor_type      = "DIMENSIONAL"
  monitor_dimension = "SERVICE"
}

# 계정 전체가 아니라 Project=kiri 태그 비용의 이상만 알린다.
resource "aws_ce_anomaly_monitor" "kiri" {
  name         = "kiri-project-monitor"
  monitor_type = "CUSTOM"

  monitor_specification = jsonencode({
    And            = null
    CostCategories = null
    Dimensions     = null
    Not            = null
    Or             = null
    Tags = {
      Key          = "Project"
      MatchOptions = null
      Values       = ["kiri"]
    }
  })
}

resource "aws_ce_anomaly_subscription" "team" {
  name             = "kiri-anomaly-alert"
  frequency        = "DAILY"
  monitor_arn_list = [aws_ce_anomaly_monitor.kiri.arn]

  dynamic "subscriber" {
    for_each = var.alert_emails
    content {
      type    = "EMAIL"
      address = subscriber.value
    }
  }

  threshold_expression {
    dimension {
      key           = "ANOMALY_TOTAL_IMPACT_ABSOLUTE"
      match_options = ["GREATER_THAN_OR_EQUAL"]
      values        = ["5"]
    }
  }
}

resource "aws_ce_anomaly_subscription" "discord" {
  name             = "kiri-anomaly-alert-discord"
  frequency        = "IMMEDIATE"
  monitor_arn_list = [aws_ce_anomaly_monitor.services.arn]

  subscriber {
    type    = "SNS"
    address = aws_sns_topic.cost_alert.arn
  }

  threshold_expression {
    dimension {
      key           = "ANOMALY_TOTAL_IMPACT_ABSOLUTE"
      match_options = ["GREATER_THAN_OR_EQUAL"]
      values        = ["5"]
    }
  }

  depends_on = [
    aws_sns_topic_policy.cost_alert,
    aws_sns_topic_subscription.cost_alert,
  ]
}

resource "aws_ce_cost_allocation_tag" "this" {
  for_each = toset(["Project", "Environment"])

  tag_key = each.value
  status  = "Active"
}
