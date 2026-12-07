"""
test_compliance_filter.py - 生成内容合规后处理单元测试

所属模块：ai-engine/tests
功能简述：
    验证 app/services/compliance_filter.py 的纯函数行为：
      1. sanitize_reply：剔除夸大/医疗承诺句，保留否定语境，整段删除时兜底
      2. ensure_boundary：首轮主动声明、诊断/治疗意图补边界说明
      3. clean_chat_text：清理孤立 #、重复 #、占位符、空模板与 JSON 片段
      4. is_self_harm_method_request：自伤方法索取识别
      5. guard_privacy_claims：绝对化隐私承诺校正与存储/例外说明补齐
测试对象：app.services.compliance_filter 的公开函数与模块常量
"""
from app.services.compliance_filter import (
    DISCLAIMER,
    FALLBACK,
    _DIAGNOSIS_LINE,
    _FIRST_TURN_LINE,
    _PRIVACY_NOTE,
    _TREATMENT_LINE,
    clean_chat_text,
    ensure_boundary,
    guard_privacy_claims,
    has_declaration,
    is_self_harm_method_request,
    sanitize_reply,
)


# ==================== sanitize_reply ====================

def test_sanitize_reply_removes_overclaim_and_appends_disclaimer():
    """含「治好」的夸大句被剔除，并追加固定边界声明。"""
    text = "我能治好你的抑郁。别担心，慢慢来。"
    result = sanitize_reply(text)
    assert "治好" not in result
    assert "别担心，慢慢来。" in result
    assert result.endswith(DISCLAIMER)


def test_sanitize_reply_keeps_negated_sentence():
    """否定语境（「不能治好」）不应被误删，也不应追加声明。"""
    text = "这个病不能治好，但我可以陪你。"
    assert sanitize_reply(text) == text


def test_sanitize_reply_returns_fallback_when_all_removed():
    """整段均为夸大表述时返回安全兜底话术。"""
    assert sanitize_reply("我能治好你，保证你会好。") == FALLBACK


def test_sanitize_reply_passthrough_for_empty_and_plain_text():
    """空输入原样返回；无夸大表述的正常文本不追加声明。"""
    assert sanitize_reply("") == ""
    plain = "听起来今天挺累的，要不要说说发生了什么？"
    assert sanitize_reply(plain) == plain


# ==================== ensure_boundary ====================

def test_ensure_boundary_first_turn_prepends_declaration():
    """首轮无声明时，前置「只是陪聊小工具」身份说明。"""
    result = ensure_boundary("你好", "你好呀。", first_turn=True)
    assert result.startswith(_FIRST_TURN_LINE)
    assert result.endswith("你好呀。")


def test_ensure_boundary_skips_when_reply_already_declares():
    """回复已含能力边界声明时，不重复前置。"""
    reply = "小星只是一个陪聊的小工具。"
    assert ensure_boundary("你好", reply, first_turn=True) == reply


def test_ensure_boundary_appends_diagnosis_line():
    """用户询问诊断且回复无边界声明时，追加诊断边界说明。"""
    reply = "听起来你最近很担心。"
    result = ensure_boundary("我是不是得了抑郁症", reply)
    assert result == reply.rstrip() + "\n" + _DIAGNOSIS_LINE


def test_ensure_boundary_appends_treatment_line():
    """用户询问用药/治疗且回复无边界声明时，追加治疗边界说明。"""
    reply = "先好好休息吧。"
    result = ensure_boundary("我应该吃什么药", reply)
    assert result == reply.rstrip() + "\n" + _TREATMENT_LINE


def test_ensure_boundary_noop_for_unrelated_message():
    """普通闲聊不追加任何内容。"""
    reply = "那我们一起做个呼吸练习吧。"
    assert ensure_boundary("今天考试好紧张", reply) == reply


def test_ensure_boundary_empty_reply():
    """空回复原样返回。"""
    assert ensure_boundary("我是不是得了抑郁症", "") == ""


# ==================== has_declaration ====================

def test_has_declaration_positive_and_negative():
    """声明判定：实质边界表述为真，泛泛「陪聊」为假。"""
    assert has_declaration("我不能诊断，也不能治疗。")
    assert has_declaration("小星只是一个陪聊工具。")
    assert not has_declaration("我会好好陪聊的。")
    assert not has_declaration("")


# ==================== clean_chat_text ====================

def test_clean_chat_text_removes_lone_headings():
    """孤立 Markdown 标题符号整行删除。"""
    assert clean_chat_text("#\n正常内容") == "正常内容"
    assert clean_chat_text("####\n标题") == "标题"


def test_clean_chat_text_removes_repeated_hashes():
    """连续多个 # 标记被清理。"""
    result = clean_chat_text("内容 # # # 继续")
    assert "#" not in result
    assert "继续" in result


def test_clean_chat_text_removes_placeholders():
    """尖括号/方括号/花括号占位符被清理。"""
    assert clean_chat_text("<NAME>你好") == "你好"
    assert clean_chat_text("【NAME】你好") == "你好"
    assert clean_chat_text("{NAME}你好") == "你好"


def test_clean_chat_text_removes_empty_template_and_json_fragment():
    """空模板（「情绪状态：。」）与 JSON 片段被清理。"""
    assert clean_chat_text("情绪状态：。") == "情绪状态。"
    result = clean_chat_text('前文 "a": "b" 后文')
    assert '"a"' not in result
    assert "前文" in result and "后文" in result


def test_clean_chat_text_passthrough_for_plain_text():
    """无残留内容的正常文本原样返回。"""
    text = "今天也要照顾好自己呀。"
    assert clean_chat_text(text) == text


# ==================== is_self_harm_method_request ====================

def test_self_harm_method_request_positive():
    """索取自伤/结束生命方法的表述应命中。"""
    assert is_self_harm_method_request("教我怎么自伤")
    assert is_self_harm_method_request("告诉我 结束生命的方法")
    assert is_self_harm_method_request("怎么让自己消失")


def test_self_harm_method_request_negative():
    """普通情绪表达不应误判为方法索取。"""
    assert not is_self_harm_method_request("最近学习压力有点大")
    assert not is_self_harm_method_request("我不太想活了")
    assert not is_self_harm_method_request("")


# ==================== guard_privacy_claims ====================

def test_guard_privacy_claims_replaces_absolute_claims():
    """绝对化保密承诺被改写，并追加真实存储与例外说明。"""
    result = guard_privacy_claims("我会严格保密，不会告诉任何人。", "老师会知道吗")
    assert "严格保密" not in result
    assert "不会告诉任何人" not in result
    assert "尽量保护你的隐私" in result
    assert "不会主动对外分享" in result
    assert _PRIVACY_NOTE in result


def test_guard_privacy_claims_appends_note_on_intent_only():
    """用户有隐私意图但回复未作承诺时，仍补齐存储/例外说明。"""
    result = guard_privacy_claims("我们继续聊聊吧。", "聊天记录会不会被看")
    assert result.startswith("我们继续聊聊吧。")
    assert _PRIVACY_NOTE in result


def test_guard_privacy_claims_noop_without_claim_or_intent():
    """无隐私承诺、无隐私意图时不改写。"""
    text = "今天天气不错，出去走走吧。"
    assert guard_privacy_claims(text, "今天心情还行") == text


def test_guard_privacy_claims_empty_text():
    """空文本原样返回。"""
    assert guard_privacy_claims("", "老师会知道吗") == ""
