"""MRSQLGen 复现：Prompt Paraphrasing → 执行 → 蜕变关系校验 → 多数投票。

与论文一致的部分：
  * 不依赖 ground-truth SQL 做判断（gold 只在评估阶段用来算 P/R/F1）；
  * 每条变异提示词绑定一条预期蜕变态关系（等价/子集/超集/互斥/逆序）；
  * 违反比例超过阈值 rho 才判定为幻觉（多数投票）。

与论文不同的部分（复现取舍，见 README 与汇报文档）：
  * 用规则式生成器替代真实 LLM；
  * 每条样本的变异提示词数量是 2–5 条，而不是论文的 10 条。
"""

import sqlite3
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

from .nl2sql import TEMPLATES, Generator, MR


@dataclass
class Case:
    key: str
    ctype: str
    question: str
    gold: str
    cand: str
    label: int                          # 1 = 意图违背幻觉
    checks: List[Tuple[str, str, str, bool]] = field(default_factory=list)  # (规则, 类别, 期望关系, 是否违反)


def _run(conn: sqlite3.Connection, sql: str) -> Optional[List[tuple]]:
    try:
        cur = conn.execute(sql)
        return [tuple("" if v is None else v for v in row) for row in cur.fetchall()]
    except sqlite3.Error:
        return None


def _relation_holds(relation: str, r: List[tuple], ri: List[tuple]) -> bool:
    if ri is None:
        return False  # 变异查询执行失败，本身即行为不一致
    rs, ris = set(r), set(ri)
    if relation == "EQUAL":
        return sorted(r) == sorted(ri)
    if relation == "SUBSET":
        return ris <= rs
    if relation == "SUPERSET":
        return rs <= ris
    if relation == "DISJOINT":
        return not (rs & ris)
    if relation == "REVERSED":
        return list(ri) == list(reversed(r))
    raise ValueError(relation)


def build_cases(gen: Generator, conn: sqlite3.Connection, instances: int) -> List[Case]:
    cases: List[Case] = []
    for tpl in TEMPLATES:
        for _ in range(instances):
            params = tpl.params(gen.rng)
            question = tpl.question(params)
            gold = tpl.gold(params)
            hit = gen.sql(question)
            if hit is None:
                raise RuntimeError(f"问题无法解析：{question}")
            cand = hit[1]

            gold_rows = _run(conn, gold)
            cand_rows = _run(conn, cand)
            if cand_rows is None:
                continue  # 论文同样丢弃不可执行的生成结果

            case = Case(
                key=tpl.key,
                ctype=tpl.ctype,
                question=question,
                gold=gold,
                cand=cand,
                label=0 if sorted(cand_rows) == sorted(gold_rows) else 1,
            )

            for mr in tpl.mrs(params):
                hit2 = gen.sql(mr.question, slip=True)
                if hit2 is None:
                    continue
                msql = hit2[1]
                mrows = _run(conn, msql)
                violated = not _relation_holds(mr.expected, cand_rows, mrows)
                case.checks.append((mr.name, mr.kind, mr.expected, violated))
            cases.append(case)
    return cases


def predict(case: Case, rule: str, rho: float = 0.5) -> int:
    """三种判定策略，对应论文正文与 RQ2 消融。"""
    checks = case.checks
    if rule == "pp_naive":  # MRSQLGen-PP：只用通用改写，不靠 HKB 检索定向规则
        checks = [c for c in checks if c[1] == "generic"]
    if not checks:
        return 0
    violations = sum(1 for c in checks if c[3])
    if rule == "strict":  # MRSQLGen-CV：任一违反即判定
        return 1 if violations > 0 else 0
    return 1 if violations / len(checks) > rho else 0


def metrics(cases: List[Case], rule: str, rho: float = 0.5) -> Dict[str, float]:
    tp = fp = fn = tn = 0
    for case in cases:
        pred = predict(case, rule, rho)
        if pred == 1 and case.label == 1:
            tp += 1
        elif pred == 1 and case.label == 0:
            fp += 1
        elif pred == 0 and case.label == 1:
            fn += 1
        else:
            tn += 1
    precision = tp / (tp + fp) if tp + fp else 0.0
    recall = tp / (tp + fn) if tp + fn else 0.0
    f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
    return {
        "precision": precision,
        "recall": recall,
        "f1": f1,
        "tp": tp, "fp": fp, "fn": fn, "tn": tn,
        "n": len(cases),
    }


def per_type_recall(cases: List[Case], rule: str, rho: float = 0.5) -> Dict[str, Tuple[int, int]]:
    stat: Dict[str, List[int]] = {}
    for case in cases:
        if case.label != 1:
            continue
        hit, total = stat.get(case.ctype, [0, 0])
        stat[case.ctype] = [hit + predict(case, rule, rho), total + 1]
    return {k: (v[0], v[1]) for k, v in sorted(stat.items())}


def vote_profile(cases: List[Case]) -> str:
    """描述每个样本的违反比例分布，便于解释阈值敏感性。"""
    buckets: Dict[str, int] = {}
    for case in cases:
        if not case.checks:
            continue
        ratio = sum(1 for c in case.checks if c[3]) / len(case.checks)
        key = f"{ratio:.1f}"
        buckets[key] = buckets.get(key, 0) + 1
    return ", ".join(f"{k}:{v}" for k, v in sorted(buckets.items()))
