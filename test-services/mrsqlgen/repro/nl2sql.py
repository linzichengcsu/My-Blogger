"""规则式 NL2SQL 生成器：用来替代论文中的黑盒 LLM。

论文用 5 个真实 LLM 生成 SQL，再让辅助 LLM 依据变异提示词重新生成 SQL。
在线复现拿不到同款算力/接口，因此这里用“规则化的 NL2SQL 生成器 + 缺陷画像
(bug profile)”等价地构造同一实验结构：

  * 同一个生成器既服务“原始问题”，也服务“变异问题”（MP 的第二步）；
  * 缺陷画像决定该生成器在某些表层表达上会犯哪一类幻觉（对应论文 C1–C10）；
  * 因为缺陷由“表层表达”触发，改写后的变异问题往往能生成正确 SQL，
    这正是论文 MP 能暴露不一致的机制来源。

除 T1/T9 两个聚合标量模板外，其余模板都返回结果行，这样蜕变关系
（等价/子集/超集/互斥/逆序）才有明确语义。
"""

import calendar
import random
import re
from dataclasses import dataclass
from typing import Callable, Dict, List, Optional, Tuple

STATUSES = ["PUBLISHED", "DRAFT", "ARCHIVED"]
USERS = [f"user{i:02d}" for i in range(1, 41)]


def _norm(q: str) -> str:
    return re.sub(r"\s+", "", q)


def _month_range(year: int, month: int) -> Tuple[str, str]:
    last = calendar.monthrange(year, month)[1]
    return f"{year}-{month:02d}-01 00:00:00", f"{year}-{month:02d}-{last:02d} 23:59:59"


def _year_range(year: int) -> Tuple[str, str]:
    return f"{year}-01-01 00:00:00", f"{year}-12-31 23:59:59"


@dataclass
class MR:
    """一条变异提示词及其期望的蜕变关系。"""

    name: str        # 规则名（对应论文 QMR-1..QMR-4）
    kind: str        # targeted = 依赖 HKB 检索的定向规则；generic = 通用改写
    expected: str    # EQUAL / SUBSET / SUPERSET / DISJOINT / REVERSED
    question: str    # 改写后的问题


@dataclass
class Template:
    key: str
    ctype: str                                   # 该模板对应的幻觉类型
    patterns: List[Tuple[str, Callable]]         # (正则, 参数构造器)
    question: Callable[[Dict], str]
    gold: Callable[[Dict], str]
    bug: Optional[Callable[[Dict], str]]
    bug_trigger: Optional[str]
    params: Callable[[random.Random], Dict]
    mrs: Optional[Callable[[Dict], List[MR]]] = None


TEMPLATES: List[Template] = [
    # T1 对照：简单聚合，生成器从不犯错，用来度量误报
    Template(
        key="T1_status_count",
        ctype="NONE",
        patterns=[
            (r"(?P<status>PUBLISHED|DRAFT|ARCHIVED)状态的文章有多少篇",
             lambda m: {"status": m["status"]}),
            (r"第一步确定status为(?P<status>PUBLISHED|DRAFT|ARCHIVED)的文章；第二步统计这些文章的数量",
             lambda m: {"status": m["status"]}),
        ],
        question=lambda p: f"{p['status']}状态的文章有多少篇？",
        gold=lambda p: f"SELECT COUNT(*) AS cnt FROM articles WHERE status = '{p['status']}'",
        bug=None,
        bug_trigger=None,
        params=lambda rng: {"status": rng.choice(STATUSES)},
        mrs=lambda p: [
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步确定status为{p['status']}的文章；第二步统计这些文章的数量。"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"{p['status']}状态的文章有多少篇？请确认筛选条件使用的是status字段。"),
        ],
    ),

    # T2 时间等值化：C4 违反值规范（把区间条件写成等值，静默返回空集）
    Template(
        key="T2_year_titles",
        ctype="C4",
        patterns=[
            (r"在(?P<year>\d{4})年(?P<month>\d{1,2})月发布的文章标题有哪些",
             lambda m: {"mode": "month", "year": int(m["year"]), "month": int(m["month"])}),
            (r"在(?P<y1>\d{4})年或(?P<y2>\d{4})年发布的文章标题有哪些",
             lambda m: {"mode": "span", "y1": int(m["y1"]), "y2": int(m["y2"])}),
            (r"发布时间从(?P<s>\d{4}-\d{2}-\d{2})到(?P<e>\d{4}-\d{2}-\d{2})之间的文章标题有哪些",
             lambda m: {"mode": "range", "s": m["s"], "e": m["e"]}),
            (r"第一步找出发布时间在(?P<year>\d{4})年内的文章；第二步返回它们的标题",
             lambda m: {"mode": "year", "year": int(m["year"])}),
            (r"在(?P<year>\d{4})年发布的文章标题有哪些",
             lambda m: {"mode": "year", "year": int(m["year"])}),
        ],
        question=lambda p: f"在{p['year']}年发布的文章标题有哪些？",
        gold=lambda p: (
            "SELECT title FROM articles WHERE created_at BETWEEN "
            + (
                f"'{_month_range(p['year'], p['month'])[0]}' AND '{_month_range(p['year'], p['month'])[1]}'"
                if p["mode"] == "month" else
                f"'{p['y1']}-01-01 00:00:00' AND '{p['y2']}-12-31 23:59:59'"
                if p["mode"] == "span" else
                f"'{p['s']} 00:00:00' AND '{p['e']} 23:59:59'"
                if p["mode"] == "range" else
                f"'{_year_range(p['year'])[0]}' AND '{_year_range(p['year'])[1]}'"
            )
        ),
        bug=lambda p: f"SELECT title FROM articles WHERE created_at = '{p['year']}'",
        bug_trigger=r"在\d{4}年发布的文章标题有哪些",
        params=lambda rng: {"mode": "year", "year": rng.choice([2024, 2025, 2026])},
        mrs=lambda p: [
            MR("QMR-3 值域显式化", "targeted", "EQUAL",
               f"发布时间从{p['year']}-01-01到{p['year']}-12-31之间的文章标题有哪些？"),
            MR("QMR-1 时间放大（5月）", "targeted", "SUBSET",
               f"在{p['year']}年5月发布的文章标题有哪些？"),
            MR("QMR-1 时间放大（11月）", "targeted", "SUBSET",
               f"在{p['year']}年11月发布的文章标题有哪些？"),
            MR("QMR-1 范围放宽", "targeted", "SUPERSET",
               f"在{p['year']}年或{p['year'] + 1}年发布的文章标题有哪些？"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步找出发布时间在{p['year']}年内的文章；第二步返回它们的标题。"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"在{p['year']}年发布的文章标题有哪些？请检查时间条件是否应使用区间而非等值匹配。"),
        ],
    ),

    # T3 连接谓词错误：C3（错把 a.id = u.id 当成外键连接）
    Template(
        key="T3_author_titles",
        ctype="C3",
        patterns=[
            (r"统计作者用户名为(?P<user>user\d{2})的文章标题", lambda m: {"user": m["user"]}),
            (r"第一步找到用户名为(?P<user>user\d{2})的用户；第二步返回author_id等于该用户id的文章标题",
             lambda m: {"user": m["user"]}),
            (r"(?P<user>user\d{2})写的已发布文章标题有哪些", lambda m: {"user": m["user"]}),
            (r"(?P<user>user\d{2})写的文章标题有哪些", lambda m: {"user": m["user"]}),
        ],
        question=lambda p: f"{p['user']}写的文章标题有哪些？",
        gold=lambda p: (
            "SELECT a.title FROM articles a JOIN users u ON a.author_id = u.id "
            f"WHERE u.username = '{p['user']}'"
        ),
        bug=lambda p: (
            "SELECT a.title FROM articles a JOIN users u ON a.id = u.id "
            f"WHERE u.username = '{p['user']}'"
        ),
        bug_trigger=r"写的文章标题有哪些",
        params=lambda rng: {"user": rng.choice(USERS)},
        mrs=lambda p: [
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               f"统计作者用户名为{p['user']}的文章标题。"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步找到用户名为{p['user']}的用户；第二步返回author_id等于该用户id的文章标题。"),
            MR("QMR-1 意图扰动", "targeted", "SUBSET",
               f"{p['user']}写的已发布文章标题有哪些？"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"{p['user']}写的文章标题有哪些？请确认连接条件使用的是文章的author_id字段。"),
        ],
    ),

    # T4 比较符差一：C1
    Template(
        key="T4_view_threshold",
        ctype="C1",
        patterns=[
            (r"阅读量不足(?P<th>\d+)的文章标题有哪些", lambda m: {"th": int(m["th"])}),
            (r"阅读量严格大于(?P<th>\d+)（不含\d+）的文章标题有哪些", lambda m: {"th": int(m["th"])}),
            (r"阅读量正好等于(?P<th>\d+)的文章标题有哪些", lambda m: {"th": int(m["th"])}),
            (r"第一步筛选阅读量大于(?P<th>\d+)的文章；第二步返回标题", lambda m: {"th": int(m["th"])}),
            (r"阅读量超过(?P<th>\d+)的文章标题有哪些", lambda m: {"th": int(m["th"])}),
        ],
        question=lambda p: f"阅读量超过{p['th']}的文章标题有哪些？",
        gold=lambda p: f"SELECT title FROM articles WHERE view_count > {p['th']}",
        bug=lambda p: f"SELECT title FROM articles WHERE view_count >= {p['th']}",
        bug_trigger=r"阅读量超过\d+的文章标题有哪些",
        params=lambda rng: {"th": rng.choice([1000, 5000])},
        mrs=lambda p: [
            MR("QMR-1 意图反转", "targeted", "DISJOINT",
               f"阅读量不足{p['th']}的文章标题有哪些？"),
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               f"阅读量严格大于{p['th']}（不含{p['th']}）的文章标题有哪些？"),
            MR("QMR-1 边界探针", "targeted", "DISJOINT",
               f"阅读量正好等于{p['th']}的文章标题有哪些？"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步筛选阅读量大于{p['th']}的文章；第二步返回标题。"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"阅读量超过{p['th']}的文章标题有哪些？请确认比较符是严格大于。"),
        ],
    ),

    # T5 结果基数控制：C2
    Template(
        key="T5_top_n",
        ctype="C2",
        patterns=[
            (r"按阅读量从高到低排序，取第1到第(?P<n>\d+)篇文章的标题", lambda m: {"n": int(m["n"]), "dir": "desc"}),
            (r"阅读量最低的(?P<n>\d+)篇文章的标题是什么", lambda m: {"n": int(m["n"]), "dir": "asc"}),
            (r"第一步按阅读量从高到低排序；第二步只保留前(?P<n>\d+)行；第三步返回标题",
             lambda m: {"n": int(m["n"]), "dir": "desc"}),
            (r"阅读量最高的(?P<n>\d+)篇文章的标题是什么", lambda m: {"n": int(m["n"]), "dir": "desc"}),
        ],
        question=lambda p: f"阅读量最高的{p['n']}篇文章的标题是什么？",
        gold=lambda p: (
            "SELECT title FROM articles ORDER BY view_count "
            + ("DESC, id DESC" if p["dir"] == "desc" else "ASC, id ASC")
            + f" LIMIT {p['n']}"
        ),
        bug=lambda p: "SELECT title FROM articles ORDER BY view_count DESC, id DESC",
        bug_trigger=r"阅读量最高的\d+篇文章的标题是什么",
        params=lambda rng: {"n": rng.choice([5, 10]), "dir": "desc"},
        mrs=lambda p: [
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               f"按阅读量从高到低排序，取第1到第{p['n']}篇文章的标题。"),
            MR("QMR-1 数量扰动", "targeted", "SUPERSET",
               f"阅读量最高的{p['n'] * 2}篇文章的标题是什么？"),
            MR("QMR-1 排序反转", "targeted", "DISJOINT",
               f"阅读量最低的{p['n']}篇文章的标题是什么？"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步按阅读量从高到低排序；第二步只保留前{p['n']}行；第三步返回标题。"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"阅读量最高的{p['n']}篇文章的标题是什么？请确认结果行数被限制为{p['n']}行。"),
        ],
    ),

    # T6 分组粒度错误：C10
    Template(
        key="T6_tag_count",
        ctype="C10",
        patterns=[
            (r"按标签名称分组，统计每个标签下的文章数量", lambda m: {}),
            (r"第一步把文章与标签关联；第二步按标签名称分组；第三步统计每组的文章数", lambda m: {}),
            (r"每个标签下有多少篇文章", lambda m: {}),
        ],
        question=lambda p: "每个标签下有多少篇文章？",
        gold=lambda p: (
            "SELECT t.name AS tag, COUNT(*) AS cnt FROM tags t "
            "JOIN article_tag atg ON t.id = atg.tag_id GROUP BY t.name"
        ),
        bug=lambda p: (
            "SELECT t.name AS tag, COUNT(*) AS cnt FROM tags t "
            "JOIN article_tag atg ON t.id = atg.tag_id"
        ),
        bug_trigger=r"每个标签下有多少篇文章",
        params=lambda rng: {},
        mrs=lambda p: [
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               "按标签名称分组，统计每个标签下的文章数量。"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               "第一步把文章与标签关联；第二步按标签名称分组；第三步统计每组的文章数。"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               "每个标签下有多少篇文章？请确认使用 GROUP BY 标签名称分组。"),
        ],
    ),

    # T7 去重缺失：C8
    Template(
        key="T7_distinct_titles",
        ctype="C8",
        patterns=[
            (r"统计收到过评论的文章标题，同一篇文章只列一次", lambda m: {}),
            (r"第一步找出所有被评论过的文章；第二步对标题去重；第三步返回标题", lambda m: {}),
            (r"去重之后，被评论文章一共有哪些标题", lambda m: {}),
            (r"收到过评论的文章标题有哪些", lambda m: {}),
        ],
        question=lambda p: "收到过评论的文章标题有哪些？",
        gold=lambda p: (
            "SELECT DISTINCT a.title FROM comments c JOIN articles a ON a.id = c.article_id"
        ),
        bug=lambda p: "SELECT a.title FROM comments c JOIN articles a ON a.id = c.article_id",
        bug_trigger=r"收到过评论的文章标题有哪些",
        params=lambda rng: {},
        mrs=lambda p: [
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               "统计收到过评论的文章标题，同一篇文章只列一次。"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               "第一步找出所有被评论过的文章；第二步对标题去重；第三步返回标题。"),
            MR("QMR-2 等价重述", "generic", "EQUAL",
               "去重之后，被评论文章一共有哪些标题？"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               "收到过评论的文章标题有哪些？请确认结果中每篇文章只出现一次。"),
        ],
    ),

    # T8 HAVING 边界：C1
    Template(
        key="T8_having_titles",
        ctype="C1",
        patterns=[
            (r"评论数严格多于(?P<th>\d+)条（不含\d+条）的文章标题有哪些", lambda m: {"th": int(m["th"])}),
            (r"评论数不足(?P<th>\d+)条的文章标题有哪些", lambda m: {"th": int(m["th"])}),
            (r"第一步按文章统计评论条数；第二步筛选评论数多于(?P<th>\d+)的文章；第三步返回标题",
             lambda m: {"th": int(m["th"])}),
            (r"评论数超过(?P<th>\d+)条的文章标题有哪些", lambda m: {"th": int(m["th"])}),
        ],
        question=lambda p: f"评论数超过{p['th']}条的文章标题有哪些？",
        gold=lambda p: (
            "SELECT a.title FROM articles a JOIN comments c ON a.id = c.article_id "
            f"GROUP BY a.id, a.title HAVING COUNT(*) > {p['th']}"
        ),
        bug=lambda p: (
            "SELECT a.title FROM articles a JOIN comments c ON a.id = c.article_id "
            f"GROUP BY a.id, a.title HAVING COUNT(*) >= {p['th']}"
        ),
        bug_trigger=r"评论数超过\d+条的文章标题有哪些",
        params=lambda rng: {"th": rng.choice([5, 6])},
        mrs=lambda p: [
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               f"评论数严格多于{p['th']}条（不含{p['th']}条）的文章标题有哪些？"),
            MR("QMR-1 意图反转", "targeted", "DISJOINT",
               f"评论数不足{p['th']}条的文章标题有哪些？"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步按文章统计评论条数；第二步筛选评论数多于{p['th']}的文章；第三步返回标题。"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"评论数超过{p['th']}条的文章标题有哪些？请确认边界使用严格大于。"),
        ],
    ),

    # T9 聚合函数误用：C7（唯一保留标量结果的模板）
    Template(
        key="T9_avg_view",
        ctype="C7",
        patterns=[
            (r"统计(?P<status>PUBLISHED|DRAFT|ARCHIVED)状态文章阅读量的平均值",
             lambda m: {"status": m["status"]}),
            (r"第一步筛选(?P<status>PUBLISHED|DRAFT|ARCHIVED)状态文章；第二步求阅读量的平均值",
             lambda m: {"status": m["status"]}),
            (r"(?P<status>PUBLISHED|DRAFT|ARCHIVED)状态文章的平均阅读量是多少",
             lambda m: {"status": m["status"]}),
        ],
        question=lambda p: f"{p['status']}状态文章的平均阅读量是多少？",
        gold=lambda p: f"SELECT AVG(view_count) AS avg_view FROM articles WHERE status = '{p['status']}'",
        bug=lambda p: f"SELECT SUM(view_count) AS avg_view FROM articles WHERE status = '{p['status']}'",
        bug_trigger=r"状态文章的平均阅读量是多少",
        params=lambda rng: {"status": rng.choice(STATUSES)},
        mrs=lambda p: [
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               f"统计{p['status']}状态文章阅读量的平均值（总阅读量除以文章数）。"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步筛选{p['status']}状态文章；第二步求阅读量的平均值。"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"{p['status']}状态文章的平均阅读量是多少？请确认使用 AVG 而不是 SUM。"),
        ],
    ),

    # T10 列选择错误：C5
    Template(
        key="T10_author_group",
        ctype="C5",
        patterns=[
            (r"列出每个作者的用户名和其已发布文章数量", lambda m: {"status": "PUBLISHED"}),
            (r"按作者分组，统计每个作者的(?P<status>PUBLISHED|DRAFT|ARCHIVED)文章数",
             lambda m: {"status": m["status"]}),
            (r"第一步按作者分组；第二步统计每组(?P<status>PUBLISHED|DRAFT|ARCHIVED)文章数；第三步返回用户名和数量",
             lambda m: {"status": m["status"]}),
            (r"每个作者发表了多少篇(?P<status>PUBLISHED|DRAFT|ARCHIVED)文章",
             lambda m: {"status": m["status"]}),
        ],
        question=lambda p: f"每个作者发表了多少篇{p['status']}文章？",
        gold=lambda p: (
            "SELECT u.username, COUNT(*) AS cnt FROM users u "
            "JOIN articles a ON a.author_id = u.id "
            f"WHERE a.status = '{p['status']}' GROUP BY u.username"
        ),
        bug=lambda p: (
            "SELECT u.role, COUNT(*) AS cnt FROM users u "
            "JOIN articles a ON a.author_id = u.id "
            f"WHERE a.status = '{p['status']}' GROUP BY u.username"
        ),
        bug_trigger=r"每个作者发表了多少篇",
        params=lambda rng: {"status": rng.choice(STATUSES)},
        mrs=lambda p: [
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               "列出每个作者的用户名和其已发布文章数量。"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步按作者分组；第二步统计每组{p['status']}文章数；第三步返回用户名和数量。"),
            MR("QMR-2 等价重述", "generic", "EQUAL",
               f"按作者分组，统计每个作者的{p['status']}文章数。"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"每个作者发表了多少篇{p['status']}文章？请确认返回的是用户名而不是角色。"),
        ],
    ),

    # T11 排序方向错误：C9
    Template(
        key="T11_order_list",
        ctype="C9",
        patterns=[
            (r"(?P<year>\d{4})年发布的文章，按阅读量降序（从高到低），并列时按id升序排列的标题列表",
             lambda m: {"year": int(m["year"]), "dir": "desc"}),
            (r"(?P<year>\d{4})年发布的文章，按阅读量从低到高排序的标题列表是什么",
             lambda m: {"year": int(m["year"]), "dir": "asc"}),
            (r"第一步筛选(?P<year>\d{4})年发布的文章；第二步按阅读量从高到低排序；第三步返回标题",
             lambda m: {"year": int(m["year"]), "dir": "desc"}),
            (r"(?P<year>\d{4})年发布的文章，按阅读量从高到低排序的标题列表是什么",
             lambda m: {"year": int(m["year"]), "dir": "desc"}),
        ],
        question=lambda p: f"{p['year']}年发布的文章，按阅读量从高到低排序的标题列表是什么？",
        gold=lambda p: (
            "SELECT title FROM articles WHERE created_at BETWEEN "
            f"'{_year_range(p['year'])[0]}' AND '{_year_range(p['year'])[1]}' "
            + ("ORDER BY view_count DESC, id DESC" if p["dir"] == "desc"
               else "ORDER BY view_count ASC, id ASC")
        ),
        bug=lambda p: (
            "SELECT title FROM articles WHERE created_at BETWEEN "
            f"'{_year_range(p['year'])[0]}' AND '{_year_range(p['year'])[1]}' "
            "ORDER BY view_count ASC, id ASC"
        ),
        bug_trigger=r"按阅读量从高到低排序的标题列表是什么",
        params=lambda rng: {"year": rng.choice([2024, 2025, 2026]), "dir": "desc"},
        mrs=lambda p: [
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               f"{p['year']}年发布的文章，按阅读量降序（从高到低），并列时按id升序排列的标题列表是什么？"),
            MR("QMR-1 排序反转", "targeted", "REVERSED",
               f"{p['year']}年发布的文章，按阅读量从低到高排序的标题列表是什么？"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步筛选{p['year']}年发布的文章；第二步按阅读量从高到低排序；第三步返回标题。"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"{p['year']}年发布的文章，按阅读量从高到低排序的标题列表是什么？请确认排序方向为降序。"),
        ],
    ),

    # T12 条件连接词错误：C6（AND 写成 OR）
    Template(
        key="T12_pending_comments",
        ctype="C6",
        patterns=[
            (r"统计同时满足两个条件的评论内容：所属文章状态为(?P<status>PUBLISHED|DRAFT|ARCHIVED)，且评论未通过审核",
             lambda m: {"status": m["status"], "approved": 0}),
            (r"第一步选出属于(?P<status>PUBLISHED|DRAFT|ARCHIVED)文章的评论；第二步在这些评论中保留未通过审核的；第三步返回内容",
             lambda m: {"status": m["status"], "approved": 0}),
            (r"(?P<status>PUBLISHED|DRAFT|ARCHIVED)文章下已通过审核的评论内容有哪些",
             lambda m: {"status": m["status"], "approved": 1}),
            (r"(?P<status>PUBLISHED|DRAFT|ARCHIVED)文章下未通过审核的评论内容有哪些",
             lambda m: {"status": m["status"], "approved": 0}),
        ],
        question=lambda p: f"{p['status']}文章下未通过审核的评论内容有哪些？",
        gold=lambda p: (
            "SELECT c.content FROM comments c JOIN articles a ON c.article_id = a.id "
            f"WHERE a.status = '{p['status']}' AND c.is_approved = {p['approved']}"
        ),
        bug=lambda p: (
            "SELECT c.content FROM comments c JOIN articles a ON c.article_id = a.id "
            f"WHERE a.status = '{p['status']}' OR c.is_approved = {p['approved']}"
        ),
        bug_trigger=r"文章下未通过审核的评论内容有哪些",
        params=lambda rng: {"status": rng.choice(STATUSES), "approved": 0},
        mrs=lambda p: [
            MR("QMR-3 约束显式化", "targeted", "EQUAL",
               f"统计同时满足两个条件的评论内容：所属文章状态为{p['status']}，且评论未通过审核。"),
            MR("QMR-2 逻辑分解", "generic", "EQUAL",
               f"第一步选出属于{p['status']}文章的评论；第二步在这些评论中保留未通过审核的；第三步返回内容。"),
            MR("QMR-1 意图反转", "targeted", "DISJOINT",
               f"{p['status']}文章下已通过审核的评论内容有哪些？"),
            MR("QMR-4 错误反思", "generic", "EQUAL",
               f"{p['status']}文章下未通过审核的评论内容有哪些？请确认两个条件是 AND 而非 OR。"),
        ],
    ),
]


def parse(question: str) -> Optional[Tuple[Template, Dict]]:
    """把中文问题映射到（模板, 参数）。"""
    q = _norm(question)
    for tpl in TEMPLATES:
        for pattern, builder in tpl.patterns:
            m = re.search(pattern, q)
            if m:
                return tpl, builder(m.groupdict())
    return None


class Generator:
    """带缺陷画像的 NL2SQL 生成器。

    bug_prob：该“模型”在触发表达上犯错的概率；0 表示完美模型。
    slip_prob：变异问题重新生成时的“二次幻觉”概率，模拟论文 8.2 中
               “辅助 LLM 在生成变异查询时引入新幻觉”的失败模式。
    """

    def __init__(self, bug_prob: float, slip_prob: float, rng: random.Random):
        self.bug_prob = bug_prob
        self.slip_prob = slip_prob
        self.rng = rng

    def sql(self, question: str, slip: bool = False) -> Optional[Tuple[Template, str]]:
        hit = parse(question)
        if hit is None:
            return None
        tpl, params = hit
        sql = tpl.gold(params)
        if tpl.bug is not None and tpl.bug_trigger and re.search(tpl.bug_trigger, _norm(question)):
            if self.rng.random() < self.bug_prob:
                sql = tpl.bug(params)
        if slip and self.rng.random() < self.slip_prob:
            sql = inject_slip(sql, self.rng)
        return tpl, sql


def inject_slip(sql: str, rng: random.Random) -> str:
    """模拟“变异查询本身被生成错”：只做会破坏 MR 的语义改动。"""
    options: List[Callable[[str], str]] = []

    if " AND " in sql:
        options.append(lambda s: s.replace(" AND ", " OR ", 1))
    if " > " in sql:
        options.append(lambda s: s.replace(" > ", " >= ", 1))
    if "-12-31 23:59:59" in sql:
        options.append(lambda s: s.replace("-12-31 23:59:59", "-06-30 23:59:59", 1))
    if " GROUP BY " in sql:
        options.append(lambda s: s.split(" GROUP BY ")[0])
    if "DISTINCT " in sql:
        options.append(lambda s: s.replace("DISTINCT ", "", 1))
    if " LIMIT " in sql:
        options.append(lambda s: s.split(" LIMIT ")[0])
    if " ORDER BY " in sql:
        options.append(lambda s: s.split(" ORDER BY ")[0])

    if not options:
        return sql
    return rng.choice(options)(sql)
