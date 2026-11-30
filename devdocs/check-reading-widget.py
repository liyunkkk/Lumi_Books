#!/usr/bin/env python3
"""Offline resource/DAO contract checks. No SDK or APK build; not a substitute for device tests."""
from pathlib import Path
from xml.etree import ElementTree as ET
import re
import sqlite3

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'app/src/main'
RES = MAIN / 'res'
SRC = MAIN / 'java/com/huangder/lumibooks'
WIDGET = SRC / 'widget'
A = '{http://schemas.android.com/apk/res/android}'
checks = []

def check(label, condition):
    if not condition:
        raise AssertionError(label)
    checks.append(label)

manifest = ET.parse(MAIN/'AndroidManifest.xml').getroot()
info = ET.parse(RES/'xml/cover_flow_widget_info.xml').getroot()
rec = next(r for r in manifest.iter('receiver') if r.get(A+'name') == '.widget.CoverFlowWidgetProvider')
conf = next(r for r in manifest.iter('activity') if r.get(A+'name') == '.widget.ReadingWidgetConfigActivity')
check('original receiver and metadata', rec.find('meta-data').get(A+'resource') == '@xml/cover_flow_widget_info')
check('validated configuration activity route', info.get(A+'configure') == 'com.huangder.lumibooks'+conf.get(A+'name') and conf.get(A+'exported') == 'true')
check('supports launcher reconfiguration', {'reconfigurable','configuration_optional'} == set(info.get(A+'widgetFeatures').split('|')))
check('no periodic redraw', info.get(A+'updatePeriodMillis') == '0')
check('4x2 placement and resizing', (info.get(A+'targetCellWidth'),info.get(A+'targetCellHeight'),info.get(A+'minResizeWidth')) == ('4','2','180dp'))
check('no synthetic sample at first real inflation', info.get(A+'initialLayout') == '@layout/widget_reading_empty')
check('instant in-place upgrade hook', any(a.get(A+'name') == 'android.intent.action.MY_PACKAGE_REPLACED' for a in rec.iter('action')))
check('in-app fallback for non-reconfigurable launchers', 'ReadingWidgetConfigActivity.openFromSettings(context)' in (SRC/'ui/settings/SettingsDetailScreens.kt').read_text())

layouts = list((RES/'layout').glob('widget_reading_*.xml'))
allowed_tags = {'FrameLayout','LinearLayout','ImageView','TextView','ProgressBar'}
ids = {}
for file in layouts:
    root = ET.parse(file).getroot()
    view_ids = [v.get(A+'id','').split('/')[-1] for v in root.iter() if v.get(A+'id')]
    ids[file.stem] = set(view_ids)
    check(f'{file.stem}: RemoteViews-safe classes', all(v.tag in allowed_tags for v in root.iter()))
    check(f'{file.stem}: no ambiguous IDs', len(set(view_ids)) == len(view_ids))
    check(f'{file.stem}: shared root', root.get(A+'id') == '@+id/rw_root')
common = set('rw_root rw_plate rw_veil rw_art rw_inner rw_title rw_percent rw_action rw_progress rw_location rw_kicker'.split())
check('wide/compact common ID contract', common <= ids['widget_reading_wide'] & ids['widget_reading_compact'])
check('only wide exposes switch', 'rw_next' in ids['widget_reading_wide'] and 'rw_next' not in ids['widget_reading_compact'])
wide = ET.parse(RES/'layout/widget_reading_wide.xml').getroot()
next_view = next(v for v in wide.iter() if v.get(A+'id') == '@+id/rw_next')
check('next-book tap target at least 48x48dp', all(int(next_view.get(A+k).removesuffix('dp')) >= 48 for k in ['layout_width','layout_height']))
all_ids = set.union(*ids.values())
views = (WIDGET/'ReadingCardViews.kt').read_text()
check('every bound ID exists', set(re.findall(r'R\.id\.(rw_\w+)', views)) <= all_ids)

base_strings = set()
for file in (RES/'values').glob('*.xml'):
    base_strings.update(e.get('name') for e in ET.parse(file).getroot() if e.tag == 'string')
base = {e.get('name'): e.text or '' for e in ET.parse(RES/'values/reading_widget.xml').getroot()}
for file in sorted(RES.glob('values-*/reading_widget.xml')):
    entries = {e.get('name'): e.text or '' for e in ET.parse(file).getroot()}
    check(f'{file.parent.name}: resource & placeholder parity', entries.keys() == base.keys() and all(sorted(re.findall(r'%\d+\$[sd]', v)) == sorted(re.findall(r'%\d+\$[sd]', entries[k])) for k,v in base.items()))
kt = '\n'.join(p.read_text() for p in (list(WIDGET.glob('Reading*.kt')) + [WIDGET/'CoverFlowWidgetProvider.kt']))
check('Kotlin string resources resolve', set(re.findall(r'(?<!android\.)R\.string\.(\w+)',kt)) <= base_strings)
check('Kotlin art resources resolve', all((RES/'drawable'/f'{k}.xml').is_file() for k in re.findall(r'R\.drawable\.(rw_\w+)',kt)))
for file in [*layouts, *sorted((RES/'drawable').glob('rw_*.xml')), RES/'xml/cover_flow_widget_info.xml']:
    ET.parse(file)
    for kind,key in re.findall(r'@(drawable|string|layout)/([\w]+)',file.read_text()):
        assert key in base_strings if kind == 'string' else (RES/kind/f'{key}.xml').is_file(), (file,key)
check('XML reference graph resolves', True)

# Run the same SQL used by Room for both the widget snapshot and its change observer.
dao = (SRC/'data/local/dao/BookDao.kt').read_text(); sql = ''.join(re.findall(r'"([^"]+)"', dao.split('private const val READING_CARD_BOOKS = ',1)[1].strip()))
check('Room observer/snapshot share the query', dao.count('@Query(READING_CARD_BOOKS)') == 2)
with sqlite3.connect(':memory:') as db:
    db.execute('CREATE TABLE books(id TEXT PRIMARY KEY,title TEXT,author TEXT,coverPath TEXT,readingProgress REAL,locatorJson TEXT,lastReadTime INTEGER,isHidden INT,isArchived INT,isMissing INT,isCloudOnly INT)')
    def result(limit=5): return [r[0] for r in db.execute(sql,{'limit':limit})]
    check('empty shelf', result() == [])
    def add(id,t,flags=(0,0,0,0)):db.execute('INSERT INTO books VALUES (?,?,?,?,?,?,?,?,?,?,?)',(id,'book','',None,.37,None,t,*flags))
    add('a',30); add('c',10); add('b',30)
    check('recent order with deterministic tie-break',result()==['a','b','c'])
    for i, flag in enumerate(('isHidden','isArchived','isMissing','isCloudOnly')):
        add(flag,100,tuple(int(j==i) for j in range(4)))
        check('excludes '+flag,flag not in result())
    check('source window respects limit',result(1)==['a'])
    db.execute("UPDATE books SET lastReadTime=40 WHERE id='c'");check('reorders when progress changes recency',result()[0]=='c')
    before=db.total_changes;result();check('render selection query is read-only',db.total_changes==before)
    old=re.search(r'@Query\("(SELECT id FROM books ORDER BY lastReadTime DESC LIMIT :limit)"\)',dao)[1]
    check('legacy query still sees pre-filter positions for migration',list(db.execute(old,{'limit':1}))[0][0] in ['isHidden','isArchived','isMissing','isCloudOnly'])

print(f'PASS: {len(checks)} resource, host-contract and real SQLite checks. Kotlin/device execution was not performed by this script.')
