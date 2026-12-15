"""MRSQLGen 复现实验入口。

用法（在 mrsqlgen-repro 目录下）：
    python run.py                 # 默认：两个缺陷画像 + 主结果 + 消融 + 阈值扫描
    python run.py --instances 10  # 每个模板多生成几个样本
    python run.py --selftest      # 只做自检：模板解析/蜕变态关系是否自洽
"""

import argparse
import json
import random
import sys
from pathlib import Path

from repro import db
from repro.detector import (
    build_cases,
    metrics,
    per_type_recall,
    predict,
    vote_profile,
)
from repro.nl2sql import TEMPLATES, Generator, parse

# 论文 Table 3 中 Spider 数据集的结果（用于对比的一列常量）
PAPER_SPIDER = {
    "GPT-4o": {"precision": 0.782, "recall": 0.560, "f1": 0.653},
    "CodeLlama": {"precision": 0.687, "recall": 0.973, "f1": 0.805},
    "GPT-4o-mini": {"precision": 0.651, "recall": 0.690, "f1": 0.670},
}

PROFILES = [
    ("strong", 0.45, "较强生成器（缺陷触发率 45%）"),
    ("weak", 0.80, "较弱生成器（缺陷触发率 80%）"),
]

C_TYPES = {
    "C1": "操作符误用",
    "C2": "结果基数控制错误",
    "C3": "连接逻辑幻觉",
    "C4": "违反值规范",
    "C5": "列选择错误",
    "C6": "条件逻辑幻觉",
    "C7": "聚合函数误用",
    "C8": "去重错误",
    "C9": "排序方向错误",
    "C10": "分组粒度错误",
}


def pct(x: float) -> str:
    return f"{x * 100:.1f}%"


def selftest() -> int:
    """验证：每个问题与它的每条变异问题都能解析回同一个模板。"""
    ok = True
    for tpl in TEMPLATES:
        params = tpl.params(random.Random(7))
        question = tpl.question(params)
        hit = parse(question)
        if hit is None or hit[0].key != tpl.key:
            print(f"[FAIL] 原始问题未解析到 {tpl.key}: {question}")
            ok = False
            continue
        if tpl.mrs is None:
            continue
        for mr in tpl.mrs(params):
            hit2 = parse(mr.question)
            if hit2 is None or hit2[0].key != tpl.key:
                print(f"[FAIL] {tpl.key} 的变异问题未解析: {mr.question}")
                ok = False
    print("[OK] 12 个模板及其变异提示词全部解析通过" if ok else "[ERROR] 自检失败")
    return 0 if ok else 1


def table(headers, rows) -> str:
    out = ["| " + " | ".join(headers) + " |", "|" + "|".join(["---"] * len(headers)) + "|"]
    for row in rows:
        out.append("| " + " | ".join(str(c) for c in row) + " |")
    return "\n".join(out)


def main() -> int:
    ap = argparse.ArgumentParser(description="MRSQLGen 机制级复现")
    ap.add_argument("--instances", type=int, default=6, help="每个意图模板生成多少个问题实例")
    ap.add_argument("--rho", type=float, default=0.5, help="多数投票阈值 ρ（论文为 0.8）")
    ap.add_argument("--slip", type=float, default=0.08, help="变异查询二次幻觉概率（论文 8.2 失败模式）")
    ap.add_argument("--seed", type=int, default=db.SEED)
    ap.add_argument("--out", default="results", help="结果输出目录")
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()

    if args.selftest:
        return selftest()

    conn = db.build_connection()
    data_stats = db.stats(conn)

    lines = []
    lines.append("# MRSQLGen 复现实验结果\n")
    lines.append("## 0. 实验环境\n")
    lines.append(
        table(
            ["项目", "取值"],
            [
                ["数据库", "与「行吟」博客 V1–V9 迁移同构的 SQLite 库"],
                ["数据量", ", ".join(f"{k}={v}" for k, v in data_stats.items())],
                ["NL2SQL 生成器", "规则式模板生成器 + 缺陷画像（替代黑盒 LLM）"],
                ["意图模板", f"{len(TEMPLATES)} 个，覆盖 C1–C10 及 1 个无缺陷对照"],
                ["每个模板样本数", args.instances],
                ["多数投票阈值 ρ", args.rho],
                ["变异查询二次幻觉率", args.slip],
                ["随机种子", args.seed],
            ],
        )
    )
    lines.append("")

    summary = {"config": vars(args), "profiles": {}}
    detail_tables = []

    for name, bug_prob, desc in PROFILES:
        rng = random.Random(args.seed)
        gen = Generator(bug_prob=bug_prob, slip_prob=args.slip, rng=rng)
        cases = build_cases(gen, conn, args.instances)
        hallu = sum(c.label for c in cases)

        m_major = metrics(cases, "majority", args.rho)
        m_strict = metrics(cases, "strict", args.rho)
        m_naive = metrics(cases, "pp_naive", args.rho)

        print(f"\n===== 缺陷画像：{desc} =====")
        print(f"样本数 {len(cases)}，其中幻觉 {hallu} 条（{pct(hallu / max(len(cases), 1))}）")
        print(f"违反比例分布：{vote_profile(cases)}")

        rows = [
            ["MRSQLGen（多数投票）", f"{m_major['precision']:.3f}", f"{m_major['recall']:.3f}",
             f"{m_major['f1']:.3f}", f"{m_major['tp']}/{m_major['fp']}/{m_major['fn']}/{m_major['tn']}"],
            ["MRSQLGen-CV（任一违反，论文消融）", f"{m_strict['precision']:.3f}", f"{m_strict['recall']:.3f}",
             f"{m_strict['f1']:.3f}", f"{m_strict['tp']}/{m_strict['fp']}/{m_strict['fn']}/{m_strict['tn']}"],
            ["MRSQLGen-PP（仅通用改写，论文消融）", f"{m_naive['precision']:.3f}", f"{m_naive['recall']:.3f}",
             f"{m_naive['f1']:.3f}", f"{m_naive['tp']}/{m_naive['fp']}/{m_naive['fn']}/{m_naive['tn']}"],
        ]
        tbl = table(["方法", "Precision", "Recall", "F1", "TP/FP/FN/TN"], rows)
        print(tbl)

        # 阈值敏感性
        sweep_rows = []
        for rho in [0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9]:
            m = metrics(cases, "majority", rho)
            sweep_rows.append([f"{rho:.1f}", f"{m['precision']:.3f}", f"{m['recall']:.3f}", f"{m['f1']:.3f}"])
        sweep_tbl = table(["ρ", "Precision", "Recall", "F1"], sweep_rows)
        print("\n阈值敏感性：")
        print(sweep_tbl)

        # 分类型召回
        ptr = per_type_recall(cases, "majority", args.rho)
        type_rows = []
        for ctype, (hit, total) in ptr.items():
            type_rows.append([ctype, C_TYPES.get(ctype, "-"), f"{hit}/{total}", pct(hit / total)])
        type_tbl = table(["类型", "含义", "召回", "召回率"], type_rows)
        print("\n分类型召回（MRSQLGen）：")
        print(type_tbl)

        summary["profiles"][name] = {
            "desc": desc,
            "cases": len(cases),
            "hallucinated": hallu,
            "mrsqlgen": m_major,
            "cv_strict": m_strict,
            "pp_naive": m_naive,
            "sweep": sweep_rows,
            "per_type": {k: {"hit": v[0], "total": v[1]} for k, v in ptr.items()},
            "violation_distribution": vote_profile(cases),
        }
        detail_tables.append((desc, tbl, sweep_tbl, type_tbl))

    # ---- 与原论文结果对比 ----
    cmp_rows = []
    for model in ["GPT-4o", "CodeLlama", "GPT-4o-mini"]:
        r = PAPER_SPIDER[model]
        cmp_rows.append([f"原论文 · {model} · Spider", f"{r['precision']:.3f}", f"{r['recall']:.3f}", f"{r['f1']:.3f}"])
    for name, _, desc in PROFILES:
        p = summary["profiles"][name]
        cmp_rows.append([f"小组复现 · {desc} · 博客库",
                         f"{p['mrsqlgen']['precision']:.3f}",
                         f"{p['mrsqlgen']['recall']:.3f}",
                         f"{p['mrsqlgen']['f1']:.3f}"])
    cmp_tbl = table(["设置", "Precision", "Recall", "F1"], cmp_rows)
    print("\n===== 与原论文对比 =====")
    print(cmp_tbl)

    # ---- 写文件 ----
    out_dir = Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "results.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    md = "\n".join(lines)
    for desc, tbl, sweep_tbl, type_tbl in detail_tables:
        md += f"\n## 缺陷画像：{desc}\n\n{tbl}\n\n### 阈值敏感性\n\n{sweep_tbl}\n\n### 分类型召回\n\n{type_tbl}\n\n"
    md += f"\n## 与原论文结果对比\n\n{cmp_tbl}\n"
    (out_dir / "reproduction.md").write_text(md, encoding="utf-8")
    print(f"\n结果已写入 {out_dir / 'reproduction.md'} 与 {out_dir / 'results.json'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
