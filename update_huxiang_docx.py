from pathlib import Path
from docx import Document
from docx.shared import Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn

ROOT = Path(r"G:\desktop\ruoyi-ai-main")
DOCX = ROOT / "湖湘非遗AI定制穿戴甲产业生态平台开发执行总方案.docx"
FONT = "Microsoft YaHei"
BODY = RGBColor(31, 41, 55)

def font(run, size=10.5, bold=False, color=BODY, name=FONT):
    run.font.name = name
    run._element.rPr.rFonts.set(qn("w:ascii"), name)
    run._element.rPr.rFonts.set(qn("w:hAnsi"), name)
    run._element.rPr.rFonts.set(qn("w:eastAsia"), name)
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.color.rgb = color

def shade(cell, fill):
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:fill"), fill)
    tc_pr.append(shd)

def para(doc, text, style=None):
    p = doc.add_paragraph(style=style)
    p.paragraph_format.space_after = Pt(7)
    p.paragraph_format.line_spacing = 1.45
    r = p.add_run(text)
    font(r)
    return p

def code(doc, text):
    table = doc.add_table(rows=1, cols=1)
    cell = table.cell(0, 0)
    shade(cell, "F3F6F6")
    p = cell.paragraphs[0]
    p.paragraph_format.space_after = Pt(0)
    r = p.add_run(text)
    font(r, 8.5, color=RGBColor(30, 64, 62), name="Consolas")
    doc.add_paragraph().paragraph_format.space_after = Pt(1)

def bullet(doc, text):
    p = doc.add_paragraph(style="List Bullet")
    p.paragraph_format.space_after = Pt(3)
    r = p.add_run(text)
    font(r, 10.3)

def numbered(doc, n, text):
    p = doc.add_paragraph()
    p.paragraph_format.left_indent = Pt(20)
    p.paragraph_format.first_line_indent = Pt(-16)
    p.paragraph_format.space_after = Pt(3)
    r = p.add_run(f"{n}. {text}")
    font(r, 10.3)

def heading1(doc, text):
    p = doc.add_paragraph(text, style="Heading 1")
    p.paragraph_format.keep_with_next = True
    p_pr = p._p.get_or_add_pPr()
    p_bdr = OxmlElement("w:pBdr")
    bottom = OxmlElement("w:bottom")
    bottom.set(qn("w:val"), "single")
    bottom.set(qn("w:sz"), "6")
    bottom.set(qn("w:space"), "8")
    bottom.set(qn("w:color"), "0F766E")
    p_bdr.append(bottom)
    p_pr.append(p_bdr)
    return p

def heading2(doc, text):
    return doc.add_paragraph(text, style="Heading 2")

def table(doc, headers, rows):
    t = doc.add_table(rows=1, cols=len(headers))
    t.style = "Table Grid"
    for i, value in enumerate(headers):
        c = t.rows[0].cells[i]
        shade(c, "0F766E")
        r = c.paragraphs[0].add_run(value)
        font(r, 9, True, RGBColor(255,255,255))
    for ridx, row in enumerate(rows):
        cells = t.add_row().cells
        for i, value in enumerate(row):
            if ridx % 2 == 1: shade(cells[i], "F7FAFA")
            r = cells[i].paragraphs[0].add_run(value)
            font(r, 8.8)
    doc.add_paragraph().paragraph_format.space_after = Pt(2)

doc = Document(DOCX)
for p in doc.paragraphs:
    if "版本：" in p.text:
        for run in p.runs:
            if "V1.0" in run.text:
                run.text = run.text.replace("V1.0", "V1.1")

heading1(doc, "14. RuoYi-AI 能力边界和三类 POC")
para(doc, "项目不需要 Codex Harness，也不需要 Multi-Agent。当前使用 RuoYi-AI 已有的知识库、可视化工作流、MCP 工具和 LangChain4j Agent 能力即可完成 AI 客服、运营助手和美甲 AI 创作管理。")
para(doc, "RuoYi-AI 负责知识检索、流程编排、自然语言理解和只读数据汇总；ruoyi-nail 负责交易事实、敏感数据、状态机和合规控制。AI 不得成为支付、订单、退款、结算或隐私资料的事实来源。")
heading2(doc, "14.1 三类能力矩阵")
table(doc, ["场景", "可以帮助什么", "推荐实现", "业务边界"], [
    ["AI 客服", "回答服务、预约、款式和售后政策问题，识别意图并建议转人工", "知识库 + 客服工作流 + 企业微信人工接管", "只读知识库和脱敏订单状态，不碰支付和私人资料"],
    ["运营助手", "生成经营简报、触达统计、预约分布和知识缺口分析", "ruoyi-nail 只读聚合接口 + HTTP_REQUEST + LLM_ANSWER", "只返回聚合或脱敏数据，不写业务状态"],
    ["美甲 AI 创作管理", "自然语言整理创作需求、调用生图、编排审核和重试", "MCP 创作工具 + 工作流 + 人工审核节点", "只处理设计参数，不接触支付和手部原始照片"],
])
heading2(doc, "14.2 AI 客服实施")
para(doc, "后台创建客服知识库时，向量模型必须选 EMBEDDING 类型。首批内容包括门店服务说明、预约规则、穿戴甲工艺说明、定制商品售后政策、配送说明、会员规则和已审核的文化故事卡。上传文档后，必须确认知识库、文档和切片均已启用，并通过抽样问答检查切片质量和租户隔离。")
code(doc, "START\n  → KEYWORD_EXTRACTOR\n  → KNOWLEDGE_RETRIEVER\n  → SWITCHER\n      ├─ 证据充分 → LLM_ANSWER → END\n      └─ 敏感词、证据不足或投诉 → 转人工 → END")
para(doc, "命中退款、支付争议、过敏、受伤、投诉、侵权或无法确认的信息时，只能输出转人工建议并创建接管任务，不能由模型自行承诺退款、赔偿或修改订单。")
heading2(doc, "14.3 运营助手实施")
para(doc, "在 ruoyi-nail 下新增只读、内网访问的聚合接口：")
code(doc, "/internal/ops-tools/dashboard-summary\n/internal/ops-tools/touch-task-stats\n/internal/ops-tools/appointment-heatmap\n/internal/ops-tools/knowledge-gap-report")
para(doc, "接口只返回租户范围内的聚合指标或脱敏数据，不返回客户姓名、电话、地址、支付金额、原始订单备注、手部照片路径或可反推个人身份的明细。")
code(doc, "START\n  → HTTP_REQUEST（经营摘要）\n  → HTTP_REQUEST（触达或预约统计）\n  → LLM_ANSWER\n  → END")
para(doc, "接口必须同时经过 RuoYi 权限、租户上下文、内网或服务签名校验和审计。工作流只能生成报告，不能调用订单写接口、退款接口、结算接口或删除接口。")
heading2(doc, "14.4 美甲 AI 创作管理实施")
para(doc, "将现有创作能力封装为受控 MCP 工具，例如：")
code(doc, "generate_nail_design\nquery_creation_task\nlist_design_options\nrequest_manual_review")
para(doc, "工具只接收甲型、颜色、工艺、风格、文化元素 ID、提示词和设计参考 ID 等设计数据，不接收手部原始照片、支付信息或用户完整身份资料。")
code(doc, "START\n  → 提取创作需求\n  → MCP generate_nail_design\n  → 查询异步生成结果\n  → 文化审核\n  → 工艺审核\n  → 人工采纳或重试\n  → END")
para(doc, "设计未经人工审核和用户确认，不得进入正式款式资产库，不得进入生产订单。每次生图必须记录模型、耗时、调用次数和估算成本，并设置租户级配额或预算上限。")
heading2(doc, "14.5 统一安全边界")
for item in [
    "支付回调、退款、订单状态变更、结算和删除手部档案不开放给 AI 工具；",
    "姓名、电话、地址、支付金额和手部照片原始路径不进入提示词、向量库或模型上下文；",
    "只读查询可以自动执行；创作采纳、转人工和任何写操作必须人工确认；",
    "所有工具执行均携带租户、操作者、请求 ID 并写入审计；",
    "AI 超时、证据不足、敏感意图或预算耗尽时，默认转人工；",
    "AI 故障不得影响门店预约、客户、核销和经营主链路。",
]: bullet(doc, item)
heading2(doc, "14.6 POC 实施顺序")
for i, item in enumerate([
    "AI 客服 POC：先建知识库，跑通一条问答和转人工链路；",
    "运营助手 POC：增加只读聚合接口，跑通经营简报；",
    "创作 Agent POC：封装一个 MCP 创作工具，跑通“需求 → 生图 → 人工审核”；",
    "三个 POC 稳定并通过越权、租户隔离和成本测试后，再扩展更多指标和创作工具。",
], 1): numbered(doc, i, item)
para(doc, "当前暂不采用 Multi-Agent。其 Token 消耗、延迟和调试复杂度不符合首期需求，现有工作流足以覆盖客服、运营和创作管理场景。")
doc.save(DOCX)
print(DOCX)
