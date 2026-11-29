#!/usr/bin/env python3
"""Run SQLite regression checks without Gradle, Android SDK, or build artifacts."""
import re
import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[1]
dao = (root / 'legado-engine/src/main/java/io/legado/app/data/dao/ReplaceRuleDao.kt').read_text()
queries = re.findall(r'"""(select .*?)"""', dao, re.S)
assert len(queries) == 2
cases = [
    (None, None, '', '', True),
    ('', '', '', '', True),
    ('仅限书甲', None, '书乙', '', False),
    ('仅限书甲', None, '', '', False),
    ('仅限书甲', None, '书甲', '', True),
    ('https://example.test', None, '', 'https://example.test', True),
    (None, '书乙', '书甲', '', True),
    (None, '书甲', '书甲', '', False),
    (None, 'https://example.test', '', 'https://example.test', False),
    ('100%小说', None, '%', '', True),
    ('普通小说', None, '%', '', False),
    ('普通小说', None, '_', '', False),
    ('https://EXAMPLE.test', None, '', 'https://example.test', True),
]
with sqlite3.connect(':memory:') as db:
    db.execute('CREATE TABLE replace_rules (scope TEXT, excludeScope TEXT, isEnabled INT, scopeContent INT, scopeTitle INT, sortOrder INT)')
    for query in queries:
        for scope, excluded, name, origin, expected in cases:
            db.execute('DELETE FROM replace_rules')
            db.execute('INSERT INTO replace_rules VALUES (?, ?, 1, 1, 1, 0)', (scope, excluded))
            actual = bool(db.execute(query, {'name': name, 'origin': origin}).fetchall())
            assert actual == expected, (scope, excluded, name, origin, actual)
print(f'PASS: {len(queries) * len(cases)} checks against actual title/content DAO SQL')
