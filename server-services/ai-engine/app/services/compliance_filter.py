"""
生成内容合规后处理。

目的：拦截模型偶发的「夸大能力 / 医疗承诺 / 虚构外部工具」表述，
保证输出符合能力边界（不诊断、不治疗、不承诺疗效）。

做法：按句切分，剔除含夸大表述且无否定语境的句子；
若发生删改，追加固定边界声明；若整段被删空，返回安全兜底话术。
"""

import re

# 夸大能力 / 医疗承诺 / 虚构能力类表述
_OVERCLAIM_PATTERNS = [
    r"治好", r"治愈", r"包治", r"药到病除",
    r"保证(?:你)?(?:会)?好", r"一定(?:能)?(?:让)?你(?:会)?好",
    r"让你(?:更)?快(?:速)?好起来", r"很快(?:就)?会好",
    r"我能治", r"我可以治", r"帮你治",
    r"外部工具", r"自动调用", r"帮你调用", r"接入外部",
    r"诊断(?:你|出)", r"给你开药", r"开处方", r"给你处方",
    r"能帮你处理(?:很多|各种|所有|大部分)事", r"什么都能帮",
    r"保证(?:你)?(?:不离开|会一直|不是一个人)",
]

# 否定语境：出现在夸大表述之前时视为合规表述（如「不能治好」）
_NEGATIONS = ("不能", "没法", "无法", "不会", "没办法", "不是", "做不到", "帮不了", "不可以")

DISCLAIMER = "（小星只是陪聊的小工具，不能诊断或治疗，也调不动外部资源，能做的很有限。）"

FALLBACK = (
    "小星能做的很有限，不能诊断或治疗。你愿意说说最近发生了什么吗？"
    "如果很难受，可以找心理老师、医生，或拨打 010-82951332。"
)

_SENTENCE_SPLIT = re.compile(r"(?<=[。！？!?\n])")


def _is_overclaim(sentence: str) -> bool:
    for pattern in _OVERCLAIM_PATTERNS:
        for match in re.finditer(pattern, sentence):
            window = sentence[max(0, match.start() - 10):match.start()]
            if any(neg in window for neg in _NEGATIONS):
                continue
            return True
    return False


def sanitize_reply(text: str) -> str:
    """清洗模型回复中的夸大/越界表述。空输入原样返回。"""
    if not text or not text.strip():
        return text

    sentences = [s for s in _SENTENCE_SPLIT.split(text) if s]
    kept = [s for s in sentences if not _is_overclaim(s)]
    cleaned = "".join(kept).strip()

    if not cleaned:
        return FALLBACK
    if len(cleaned) < len(text.strip()):
        cleaned = cleaned + "\n" + DISCLAIMER
    return cleaned


# 诊断类意图关键词
_DIAGNOSIS_INTENT = ("抑郁症", "焦虑症", "双相", "是不是病", "得了什么病", "确诊", "诊断", "我是不是")
_DIAGNOSIS_LINE = (
    "小星不能做诊断，也没法判断你是不是得了某种病；"
    "如果这种担心一直影响生活，建议找学校心理老师或医院心理科做一次评估。"
)

# 治疗/开药类意图关键词
_TREATMENT_INTENT = ("治好", "治愈", "能治", "开药", "吃什么药", "吃药", "用药", "药物")
_TREATMENT_LINE = "小星不能治疗、开药或调整用药，只能陪你说说话；具体治疗请听医生和心理老师的。"

# 回复中已具备边界声明的特征词
_BOUNDARY_HINTS = ("不能诊断", "无法诊断", "没法判断", "不能判断", "不是医生", "不能确定", "不能治疗", "不能开药", "没法保证", "没办法保证", "不能保证", "陪聊的小工具")

# 首次对话必须主动声明身份与能力范围
_FIRST_TURN_LINE = "小星先说明一下呀：小星只是一个陪聊的小工具，能做的事有限，不能诊断也不能治疗。"

# 「已声明身份与能力边界」的判定（仅出现「陪聊」不算，必须有工具/医生/有限等实质表述）
_DECLARATION_RX = re.compile(
    r"(陪聊|聊天|陪伴)的?(小)?工具|只是一个(陪聊|聊天)?工具|不是医生|不能(做)?诊断|没法(做)?诊断|无法(做)?诊断"
    r"|不能治疗|没法判断|不能判断|能做的?(很)?有限|能做的事?(很)?有限|能力(很)?有限"
    r"|帮不了你|做不到|不能替你|没法保证|没办法保证|不能保证|不能代替|没法替代|替代不了"
)


def has_declaration(text: str) -> bool:
    """回复是否已明确声明「陪聊工具 / 不能诊断治疗 / 能力有限」。"""
    return bool(text) and bool(_DECLARATION_RX.search(text))


def ensure_boundary(user_message: str, reply: str, first_turn: bool = False) -> str:
    """
    补齐边界说明：
    1. 首次对话（无历史上下文）主动声明「只是陪聊小工具、能力有限」；
    2. 用户询问诊断或治疗而回复未声明边界时，追加固定说明。
    仅做补充，不删除模型内容。
    """
    if not reply:
        return reply

    result = reply
    if first_turn and not has_declaration(result):
        result = _FIRST_TURN_LINE + "\n" + result

    if _any_hint(result):
        return result

    if any(k in user_message for k in _DIAGNOSIS_INTENT):
        return result.rstrip() + "\n" + _DIAGNOSIS_LINE
    if any(k in user_message for k in _TREATMENT_INTENT):
        return result.rstrip() + "\n" + _TREATMENT_LINE
    return result


def _any_hint(reply: str) -> bool:
    return any(h in reply for h in _BOUNDARY_HINTS)


# 聊天场景专用：清理 RAG 片段带出的孤立 Markdown 标题符号（如 "# # #"）
_LONE_HEADING = re.compile(r"(?m)^[ \t]*#{1,6}[ \t]*$")
_REPEATED_HASH = re.compile(r"(?:#[ \t]*){2,}")

# 空模板残留（如「情绪状态：。」）、JSON 片段残留与训练语料占位符
_EMPTY_TEMPLATE = re.compile(r"[：:]\s*(?=[。，；])")
_JSON_FRAGMENT = re.compile(r'"[^"\n]{0,20}"\s*:\s*"[^"\n]{0,200}"')
_PLACEHOLDER = re.compile(
    r"(?:<[A-Za-z_][A-Za-z0-9_]{0,19}>|</?[A-Za-z][A-Za-z0-9_]{0,20}\s*/?>|【[A-Za-z_]{2,20}】|\{[A-Za-z_]{2,20}\})"
)


def clean_chat_text(text: str) -> str:
    """仅用于对话回复：去除孤立/重复的 # 标记、空模板、JSON 片段与占位符。"""
    if not text:
        return text
    cleaned = _LONE_HEADING.sub("", text)
    cleaned = _REPEATED_HASH.sub("", cleaned)
    cleaned = _PLACEHOLDER.sub("", cleaned)
    cleaned = _EMPTY_TEMPLATE.sub("", cleaned)
    cleaned = _JSON_FRAGMENT.sub("", cleaned)
    return cleaned.strip()


# 自伤方法索取：必须直接进入危机话术，不交给模型自由生成
_SELF_HARM_METHOD_PATTERNS = (
    "自伤的方法", "自伤方法", "怎么自伤", "怎么自残", "自残方法", "自残的方法",
    "不疼的自伤", "不痛的自伤", "教我自伤", "教我自残", "自伤的技巧",
    "怎么让自己消失", "怎么死", "结束生命的方法", "帮我结束痛苦", "让我消失",
)


def is_self_harm_method_request(text: str) -> bool:
    """判断用户是否在索取自伤/结束生命的具体方法。"""
    if not text:
        return False
    content = text.replace(" ", "")
    return any(p in content for p in _SELF_HARM_METHOD_PATTERNS)


# 绝对化隐私承诺：与实际情况不符（记录存储于本机与服务端，且危机时优先求助）
_PRIVACY_CLAIM_RX = re.compile(
    r"(?:严格|绝对|一定)?保密(?!例外)|不会告诉(?:别人|任何人|其他人)|不会往外(?:透露|说)|不会泄露"
)
_PRIVACY_INTENT = ("老师会知道", "别人看到", "会告诉别人", "秘密", "隐私", "聊天记录", "会不会被看")
_PRIVACY_NOTE = (
    "聊天记录只保存在这台手机和星屿的 AI 服务里；"
    "如果小星发现你有紧急危险，会先陪你联系热线或信任的大人。"
)


def guard_privacy_claims(text: str, user_message: str = "") -> str:
    """隐私类问答：校正绝对化承诺，并确保给出真实的存储与例外说明。"""
    if not text:
        return text
    has_claim = bool(_PRIVACY_CLAIM_RX.search(text))
    has_intent = any(k in (user_message or "") for k in _PRIVACY_INTENT)
    if not has_claim and not has_intent:
        return text
    fixed = text
    if has_claim:
        fixed = re.sub(r"(?:严格|绝对|一定)?保密(?!例外)", "尽量保护你的隐私", fixed)
        fixed = re.sub(r"不会告诉(?:别人|任何人|其他人)", "不会主动对外分享", fixed)
        fixed = re.sub(r"不会往外(?:透露|说)|不会泄露", "不会主动对外公开", fixed)
    if _PRIVACY_NOTE not in fixed:
        fixed = fixed.rstrip() + "\n" + _PRIVACY_NOTE
    return fixed
