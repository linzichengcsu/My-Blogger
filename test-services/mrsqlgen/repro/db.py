"""构建与「行吟」博客生产库同构的 SQLite 数据集。

使用固定随机种子，任何一次运行得到的数据完全一致，保证实验可复现。
表结构与 src/main/resources/db/migration/V1~V9 的最终状态对齐
（users / articles / comments / tags / article_tag）。
"""

import random
import sqlite3
from datetime import datetime, timedelta

SEED = 20261214
N_USERS = 40
N_ARTICLES = 400
N_TAGS = 12

SCHEMA = """
CREATE TABLE users (
    id         INTEGER PRIMARY KEY,
    username   TEXT    NOT NULL,
    role       TEXT    NOT NULL,
    created_at TEXT    NOT NULL
);
CREATE TABLE articles (
    id         INTEGER PRIMARY KEY,
    title      TEXT    NOT NULL,
    author_id  INTEGER NOT NULL,
    status     TEXT    NOT NULL,
    view_count INTEGER NOT NULL,
    like_count INTEGER NOT NULL,
    created_at TEXT    NOT NULL
);
CREATE TABLE comments (
    id          INTEGER PRIMARY KEY,
    article_id  INTEGER NOT NULL,
    commenter_id INTEGER NOT NULL,
    content     TEXT    NOT NULL,
    is_approved INTEGER NOT NULL,
    created_at  TEXT    NOT NULL
);
CREATE TABLE tags (
    id   INTEGER PRIMARY KEY,
    name TEXT    NOT NULL
);
CREATE TABLE article_tag (
    id         INTEGER PRIMARY KEY,
    article_id INTEGER NOT NULL,
    tag_id     INTEGER NOT NULL
);
"""

TAG_NAMES = [
    "Java", "Spring", "MySQL", "架构", "性能", "测试",
    "前端", "部署", "读书", "生活", "算法", "随笔",
]

# 故意放进边界值的文章编号：让“> 1000”与“>= 1000”这类差一错误可被观察
BOUNDARY_VIEWS = {7: 1000, 19: 1000, 23: 1000, 41: 5000, 58: 5000, 66: 1000}


def _ts(rng, start: datetime, end: datetime) -> str:
    delta = int((end - start).total_seconds())
    return (start + timedelta(seconds=rng.randint(0, delta))).strftime("%Y-%m-%d %H:%M:%S")


def build_connection() -> sqlite3.Connection:
    """创建内存库并灌入确定性数据。"""
    rng = random.Random(SEED)
    conn = sqlite3.connect(":memory:")
    cur = conn.cursor()
    cur.executescript(SCHEMA)

    # 用户：2 个管理员 + 38 个普通用户
    for uid in range(1, N_USERS + 1):
        role = "ADMIN" if uid == 1 else ("SUPER_ADMIN" if uid == 2 else "USER")
        cur.execute(
            "INSERT INTO users(id, username, role, created_at) VALUES (?,?,?,?)",
            (uid, f"user{uid:02d}", role, _ts(rng, datetime(2023, 1, 1), datetime(2024, 6, 30))),
        )

    statuses = ["PUBLISHED"] * 70 + ["DRAFT"] * 20 + ["ARCHIVED"] * 10
    for aid in range(1, N_ARTICLES + 1):
        views = BOUNDARY_VIEWS.get(aid, rng.randint(0, 8000))
        cur.execute(
            "INSERT INTO articles(id, title, author_id, status, view_count, like_count, created_at)"
            " VALUES (?,?,?,?,?,?,?)",
            (
                aid,
                f"文章{aid:03d}",
                rng.randint(1, N_USERS),
                rng.choice(statuses),
                views,
                rng.randint(0, 500),
                _ts(rng, datetime(2024, 1, 1), datetime(2026, 11, 30)),
            ),
        )

    # 评论：每篇文章 0~8 条，天然产生“恰好 5 条 / 6 条”的边界样本
    cid = 1
    for aid in range(1, N_ARTICLES + 1):
        for _ in range(rng.randint(0, 8)):
            cur.execute(
                "INSERT INTO comments(id, article_id, commenter_id, content, is_approved, created_at)"
                " VALUES (?,?,?,?,?,?)",
                (
                    cid,
                    aid,
                    rng.randint(1, N_USERS),
                    f"评论{cid}",
                    1 if rng.random() < 0.75 else 0,
                    _ts(rng, datetime(2024, 1, 1), datetime(2026, 11, 30)),
                ),
            )
            cid += 1

    for tid, name in enumerate(TAG_NAMES, start=1):
        cur.execute("INSERT INTO tags(id, name) VALUES (?,?)", (tid, name))

    link_id = 1
    for aid in range(1, N_ARTICLES + 1):
        for tid in rng.sample(range(1, N_TAGS + 1), rng.randint(1, 3)):
            cur.execute(
                "INSERT INTO article_tag(id, article_id, tag_id) VALUES (?,?,?)",
                (link_id, aid, tid),
            )
            link_id += 1

    conn.commit()
    return conn


def stats(conn: sqlite3.Connection) -> dict:
    cur = conn.cursor()
    return {
        table: cur.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0]
        for table in ("users", "articles", "comments", "tags", "article_tag")
    }
