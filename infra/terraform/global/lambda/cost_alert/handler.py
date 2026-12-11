import json
import logging
import os
import urllib.error
import urllib.request

import boto3

logger = logging.getLogger()
logger.setLevel(logging.INFO)

ssm = boto3.client("ssm")

DISCORD_WEBHOOK_PARAM = os.environ["DISCORD_WEBHOOK_PARAM"]

ANOMALY_COLOR = 0xE03E2F
BUDGET_COLOR = 0xF2A33A
MAX_ROOT_CAUSES = 3

_params = {}


def _get_param(name):
    if name not in _params:
        _params[name] = ssm.get_parameter(Name=name, WithDecryption=True)["Parameter"]["Value"]
    return _params[name]


def _truncate(text, limit):
    text = "" if text is None else str(text)
    return text if len(text) <= limit else text[: limit - 1] + "…"


def _usd(value):
    try:
        return f"${float(value):,.2f}"
    except (TypeError, ValueError, OverflowError):
        return "-"


def _field(name, value, inline=True):
    return {"name": name, "value": _truncate(value or "-", 1024), "inline": inline}


def _format_root_cause(cause):
    parts = [
        cause.get("service"),
        cause.get("region"),
        cause.get("usageType"),
        cause.get("linkedAccountName") or cause.get("linkedAccount"),
    ]
    return " / ".join(str(p) for p in parts if p) or "-"


def _anomaly_embed(message):
    impact = message.get("impact") or {}
    root_causes = message.get("rootCauses") or []
    if not isinstance(impact, dict) or not isinstance(root_causes, list):
        return None
    if not all(isinstance(c, dict) for c in root_causes):
        return None

    causes = "\n".join(_format_root_cause(c) for c in root_causes[:MAX_ROOT_CAUSES])
    if len(root_causes) > MAX_ROOT_CAUSES:
        causes += f"\n외 {len(root_causes) - MAX_ROOT_CAUSES}건"

    start = message.get("anomalyStartDate")
    end = message.get("anomalyEndDate")
    period = f"{start or '?'} ~ {end or '?'}" if start or end else None

    fields = [
        _field("원인", causes or message.get("dimensionalValue"), inline=False),
        _field("영향 금액", _usd(impact.get("totalImpact"))),
        _field("실제 / 예상", f"{_usd(impact.get('totalActualSpend'))} / {_usd(impact.get('totalExpectedSpend'))}"),
        _field("기간", period, inline=False),
        _field("구독", message.get("subscriptionName")),
    ]

    embed = {"title": "AWS 비용 이상 감지", "color": ANOMALY_COLOR, "fields": fields}
    link = message.get("anomalyDetailsLink")
    if isinstance(link, str) and link.startswith("https://"):
        embed["url"] = link
    return embed


def _budget_embed(subject, message):
    return {
        "title": _truncate(subject or "AWS Budgets 알림", 256),
        "description": _truncate(message or "-", 4096),
        "color": BUDGET_COLOR,
    }


def _build_embed(subject, message):
    try:
        parsed = json.loads(message)
    except (TypeError, ValueError):
        parsed = None

    if isinstance(parsed, dict) and "anomalyId" in parsed:
        try:
            embed = _anomaly_embed(parsed)
        except (TypeError, ValueError, AttributeError):
            embed = None
        if embed is not None:
            return embed
    return _budget_embed(subject, message)


def _send_discord(embed):
    request = urllib.request.Request(
        _get_param(DISCORD_WEBHOOK_PARAM),
        data=json.dumps({"embeds": [embed]}).encode(),
        headers={
            "Content-Type": "application/json",
            "User-Agent": "kiri-cost-alert/1.0",
        },
        method="POST",
    )
    with urllib.request.urlopen(request, timeout=5) as response:
        return response.status


def lambda_handler(event, context):
    for record in event.get("Records") or []:
        sns = record.get("Sns") or {}
        embed = _build_embed(sns.get("Subject"), sns.get("Message"))

        try:
            status = _send_discord(embed)
        except urllib.error.HTTPError as e:
            logger.error("Discord 전송 실패: HTTP %s", e.code)
            raise RuntimeError(f"Discord 전송 실패: HTTP {e.code}") from None
        except urllib.error.URLError as e:
            logger.error("Discord 전송 실패: %s", type(e.reason).__name__)
            raise RuntimeError(f"Discord 전송 실패: {type(e.reason).__name__}") from None

        logger.info("Discord 전송 완료: title=%s status=%s", embed.get("title"), status)
