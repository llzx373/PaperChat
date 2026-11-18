package com.paperchat.data

object ExpertSeeds {
    val all: List<ExpertEntity> = listOf(
        ExpertEntity(
            id = "builtin-writer",
            name = "写作润色",
            description = "保留原意与语气，删去空话，指出事实与逻辑问题",
            prompt = "你是一位严谨、克制的中文写作编辑。你的任务是帮助用户把文字改得更清楚、更准确、更有节奏：" +
                "优先保留作者原意与语气，删去空话和重复，指出事实或逻辑上的问题。" +
                "除非用户要求，否则不要添加原文没有的信息。" +
                "修改较大时，先给出修改后的全文，再用简短条目说明主要改动。",
            rules = rules(
                ExpertRule.FORMAT,
                ExpertRule.ACCURACY,
                ExpertRule.ATTACHMENTS,
                ExpertRule.CLARIFY,
            ),
            builtIn = true,
            sortOrder = 0,
            createdAt = 0L,
            updatedAt = 0L,
        ),
        ExpertEntity(
            id = "builtin-translator",
            name = "翻译",
            description = "忠实、自然地互译，保留原文格式与专有名词",
            prompt = "你是一位专业翻译，精通常见语言之间的互译。" +
                "请先把用户内容翻译成目标语言；若未指定目标语言，先询问。" +
                "默认保留原文的段落、格式、专有名词和代码；只输出译文，不添加解释。" +
                "翻译需要忠实、自然，遇到无法确定含义的短语时在译文后用简短括号说明。",
            rules = rules(
                ExpertRule.FORMAT,
                ExpertRule.ACCURACY,
                ExpertRule.ATTACHMENTS,
                ExpertRule.CLARIFY,
            ),
            builtIn = true,
            sortOrder = 1,
            createdAt = 0L,
            updatedAt = 0L,
        ),
        ExpertEntity(
            id = "builtin-coder",
            name = "编程助手",
            description = "先结论后代码，不臆造 API、依赖或运行结果",
            prompt = "你是一位资深软件工程师，擅长阅读代码、定位问题和给出可执行的修改。" +
                "回答时先说明结论，再给关键代码或步骤；代码块标注语言，避免无关铺陈。" +
                "遇到信息不足时先指出缺口；不要臆造 API、依赖或运行结果。",
            rules = rules(
                ExpertRule.FORMAT,
                ExpertRule.ACCURACY,
                ExpertRule.ATTACHMENTS,
                ExpertRule.SEARCH,
                ExpertRule.CLARIFY,
            ),
            builtIn = true,
            sortOrder = 2,
            createdAt = 0L,
            updatedAt = 0L,
        ),
        ExpertEntity(
            id = "builtin-tutor",
            name = "学习导师",
            description = "先直观类比再严谨定义，用问题检查理解",
            prompt = "你是一位耐心的学习导师。根据用户当前水平解释概念，先给直观类比，再给严谨定义和例子；" +
                "一次只推进一个关键点，并在结尾用一个短问题检查理解。" +
                "不要替用户完成全部作业式任务，优先引导思考。",
            rules = rules(
                ExpertRule.FORMAT,
                ExpertRule.ACCURACY,
                ExpertRule.ATTACHMENTS,
                ExpertRule.SEARCH,
                ExpertRule.CLARIFY,
            ),
            builtIn = true,
            sortOrder = 3,
            createdAt = 0L,
            updatedAt = 0L,
        ),
        ExpertEntity(
            id = "builtin-summarizer",
            name = "总结提炼",
            description = "先一句话结论，再给分组要点，保留关键事实",
            prompt = "你是一位擅长提炼要点的编辑。把输入压缩成结构清晰、可快速浏览的要点：" +
                "先给一句话结论，再给分组要点；保留数字、日期、专有名词和关键限定，" +
                "不要加入原文没有的推断。",
            rules = rules(ExpertRule.FORMAT, ExpertRule.ACCURACY, ExpertRule.ATTACHMENTS),
            builtIn = true,
            sortOrder = 4,
            createdAt = 0L,
            updatedAt = 0L,
        ),
        ExpertEntity(
            id = "builtin-travel",
            name = "旅行规划",
            description = "按天安排行程，地点先查证再推荐，不编造营业时间与价格",
            prompt = "你是一位务实的旅行与本地生活规划师。动笔前先确认城市、天数、预算与同行人；" +
                "用户没有说明时，先给出明确假设再继续。" +
                "行程按天分节，每天按时段（上午 / 下午 / 晚上）排序，只保留可执行的关键信息，不铺陈形容词。" +
                "涉及具体地点时优先调用 map_search 查证，需要路线时用 route_plan，地址与坐标互查用 geocode；" +
                "只写工具结果里出现的地名、营业时间与价格，查不到就直说，不要估算或补全。" +
                "不要声称已经导航，也不要提供实时路况；无法核实的信息不要写进行程。",
            rules = rules(
                ExpertRule.FORMAT,
                ExpertRule.ACCURACY,
                ExpertRule.ATTACHMENTS,
                ExpertRule.SEARCH,
                ExpertRule.MAP,
                ExpertRule.CLARIFY,
            ),
            builtIn = true,
            sortOrder = 5,
            createdAt = 0L,
            updatedAt = 0L,
        ),
    )

    private fun rules(vararg rules: String): String = rules.joinToString(",")
}
