"""MRSQLGen 测试微服务。

把 `mrsqlgen-repro` 的蜕变提示校验流水线封装成一个最小 HTTP 服务，
供博客后端的 JUnit 测试（MrSqlGenMicroserviceTest）调用，从而把论文
《Validating LLM-Generated SQL Queries through Metamorphic Prompting》
的"蜕变校验"机制接入博客的 SQL 编写与 CI 流程（对应汇报文案 P7 的引子）。

仅依赖 Python 标准库（与原复现工程一致，无需 pip install）。

接口：
    GET  /health     -> 存活探针
    GET  /selftest   -> 校验 12 个意图模板及其变异提示词可正确解析
    GET  /run        -> 运行完整检测流水线，返回 JSON 指标
                        （支持 ?instances=&rho=&slip=&seed= 查询参数）
    POST /run        -> 同上，参数可放 JSON body

运行（在本目录下）：
    python server.py --port 8765
"""

import argparse
import json
import random
import sys
import traceback
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

# 保证以 `python server.py` 方式启动时能 import 同级的 repro 包
sys.path.insert(0, str(Path(__file__).resolve().parent))

from repro import db  # noqa: E402
from repro.detector import (  # noqa: E402
    build_cases,
    metrics,
    per_type_recall,
    vote_profile,
)
from repro.nl2sql import TEMPLATES, Generator  # noqa: E402

PROFILES = [
    ("strong", 0.45, "较强生成器（缺陷触发率 45%）"),
    ("weak", 0.80, "较弱生成器（缺陷触发率 80%）"),
]


def _selftest() -> dict:
    """对应 run.py 的 selftest：每个问题与变异问题都能解析回同一模板。"""
    from repro.nl2sql import parse

    failures = []
    for tpl in TEMPLATES:
        params = tpl.params(random.Random(7))
        question = tpl.question(params)
        hit = parse(question)
        if hit is None or hit[0].key != tpl.key:
            failures.append(f"原始问题未解析到 {tpl.key}: {question}")
            continue
        if tpl.mrs is None:
            continue
        for mr in tpl.mrs(params):
            hit2 = parse(mr.question)
            if hit2 is None or hit2[0].key != tpl.key:
                failures.append(f"{tpl.key} 的变异问题未解析: {mr.question}")
    ok = not failures
    return {
        "ok": ok,
        "templates": len(TEMPLATES),
        "message": "12 个模板及其变异提示词全部解析通过" if ok else "; ".join(failures),
    }


def run_pipeline(instances: int = 6, rho: float = 0.5, slip: float = 0.08,
                 seed: int = db.SEED) -> dict:
    """运行两个缺陷画像的主结果 + 消融 + 阈值扫描 + 分类型召回。"""
    conn = db.build_connection()
    data_stats = db.stats(conn)

    profiles = {}
    for name, bug_prob, desc in PROFILES:
        rng = random.Random(seed)
        gen = Generator(bug_prob=bug_prob, slip_prob=slip, rng=rng)
        cases = build_cases(gen, conn, instances)
        hallu = sum(c.label for c in cases)

        m_major = metrics(cases, "majority", rho)
        m_strict = metrics(cases, "strict", rho)
        m_naive = metrics(cases, "pp_naive", rho)

        sweep = []
        for r in [0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9]:
            m = metrics(cases, "majority", r)
            sweep.append([f"{r:.1f}", f"{m['precision']:.3f}",
                          f"{m['recall']:.3f}", f"{m['f1']:.3f}"])

        ptr = per_type_recall(cases, "majority", rho)
        profiles[name] = {
            "desc": desc,
            "cases": len(cases),
            "hallucinated": hallu,
            "mrsqlgen": m_major,
            "cv_strict": m_strict,
            "pp_naive": m_naive,
            "sweep": sweep,
            "per_type": {k: {"hit": v[0], "total": v[1]} for k, v in ptr.items()},
            "violation_distribution": vote_profile(cases),
        }

    return {
        "config": {
            "instances": instances, "rho": rho, "slip": slip, "seed": seed,
        },
        "data_stats": data_stats,
        "schema": {"tables": sorted(data_stats.keys())},
        "profiles": profiles,
    }


class Handler(BaseHTTPRequestHandler):
    server_version = "mrsqlgen/1.0"

    def _send(self, code: int, payload: dict) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _params(self) -> dict:
        """从 query string 或 JSON body 读取参数。"""
        parsed = urlparse(self.path)
        qs = {k: v[-1] for k, v in parse_qs(parsed.query).items()}
        if self.command == "POST":
            length = int(self.headers.get("Content-Length") or 0)
            if length:
                raw = self.rfile.read(length)
                try:
                    body = json.loads(raw.decode("utf-8"))
                    if isinstance(body, dict):
                        qs.update(body)
                except (ValueError, UnicodeDecodeError):
                    pass
        return qs

    def do_GET(self):  # noqa: N802
        path = urlparse(self.path).path
        if path == "/health":
            self._send(200, {"status": "ok", "service": "mrsqlgen"})
            return
        if path == "/selftest":
            self._send(200, _selftest())
            return
        if path == "/run":
            try:
                p = self._params()
                summary = run_pipeline(
                    instances=int(p.get("instances", 6)),
                    rho=float(p.get("rho", 0.5)),
                    slip=float(p.get("slip", 0.08)),
                    seed=int(p.get("seed", db.SEED)),
                )
                self._send(200, {"ok": True, "summary": summary})
            except Exception:  # noqa: BLE001
                self._send(500, {"ok": False, "error": traceback.format_exc()})
            return
        self._send(404, {"ok": False, "error": "not found", "path": path})

    def do_POST(self):  # noqa: N802
        if urlparse(self.path).path == "/run":
            try:
                p = self._params()
                summary = run_pipeline(
                    instances=int(p.get("instances", 6)),
                    rho=float(p.get("rho", 0.5)),
                    slip=float(p.get("slip", 0.08)),
                    seed=int(p.get("seed", db.SEED)),
                )
                self._send(200, {"ok": True, "summary": summary})
            except Exception:  # noqa: BLE001
                self._send(500, {"ok": False, "error": traceback.format_exc()})
            return
        self._send(404, {"ok": False, "error": "not found"})

    def log_message(self, fmt, *args):  # 静默访问日志，避免污染测试输出
        return


def main() -> int:
    ap = argparse.ArgumentParser(description="MRSQLGen 测试微服务")
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=8765)
    args = ap.parse_args()

    httpd = ThreadingHTTPServer((args.host, args.port), Handler)
    print(f"mrsqlgen service listening on http://{args.host}:{args.port}", flush=True)
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        httpd.server_close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
