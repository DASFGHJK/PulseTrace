#!/usr/bin/env python3
"""Convert an existing single-process Simpleperf export into SO sample points."""
import argparse
import csv
import hashlib
import os
from pathlib import Path
import re
import sys

HEADER = ('start_us', 'duration_us', 'cpu_us', 'tid', 'library', 'symbol', 'status')


def label(value):
    if not value or value in ('[unknown]', 'unknown'):
        return 'unknown'
    # Keep profile symbol labels, not paths or addresses. Disambiguate lossy edits.
    short = re.sub(r'[^A-Za-z0-9_.:+$~-]', '_', value)
    if not re.match(r'[A-Za-z0-9_]', short):
        short = '_' + short
    if short != value or len(short) > 120:
        short = short[:108] + '_' + hashlib.sha256(value.encode()).hexdigest()[:10]
    return short


def collect(report, pid=None, event=None):
    rows = []
    pids, events = set(), set()
    while True:
        sample = report.GetNextSample()
        if sample is None:
            break
        if sample.in_kernel or (pid is not None and sample.pid != pid):
            continue
        key = report.GetEventOfCurrentSample().name
        if event and key != event:
            continue
        sym = report.GetSymbolOfCurrentSample()
        name = Path(sym.dso_name).name
        if not name.endswith('.so') or not sample.tid:
            continue
        pids.add(sample.pid)
        events.add(key)
        if len(pids) > 1:
            raise ValueError('多个进程，请指定 --pid，避免混合不同应用。')
        if len(events) > 1:
            raise ValueError('包含多个采样事件，请用 --event 指定一个名称。')
        if not re.fullmatch(r'[A-Za-z0-9_][A-Za-z0-9_.:+$~-]{0,116}\.so', name):
            name = label(name[:-3])[:117] + '.so'
        rows.append((sample.time, sample.tid, name, label(sym.symbol_name)))
        if len(rows) > 20000:
            raise ValueError('超过 20000 条，请缩短输入文件的采样范围。')
    if not rows:
        raise ValueError('没有匹配的用户态 SO 样本。')
    rows.sort()
    first = rows[0][0]
    return [((ts - first) // 1000, '', '', tid, lib, sym, 'sample') for ts, tid, lib, sym in rows]


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('record', type=Path)
    p.add_argument('--ndk', type=Path, default=os.getenv('ANDROID_NDK_HOME'))
    p.add_argument('--pid', type=int)
    p.add_argument('--event')
    p.add_argument('--out', type=Path, default=Path('mcp/data/PulseTrace-SO.csv'))
    args = p.parse_args()
    if not args.ndk or not (args.ndk / 'simpleperf/simpleperf_report_lib.py').is_file():
        p.error('请设置 ANDROID_NDK_HOME 或传入 --ndk。')
    if not args.record.is_file():
        p.error('找不到 perf.data。')
    sys.path.insert(0, str(args.ndk.resolve() / 'simpleperf'))
    from simpleperf_report_lib import ReportLib
    lib = ReportLib()
    try:
        lib.SetRecordFile(str(args.record.resolve()))
        rows = collect(lib, args.pid, args.event)
    finally:
        lib.Close()
    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open('x', encoding='utf-8', newline='') as out:
        writer = csv.writer(out, lineterminator='\n')
        writer.writerow(HEADER)
        writer.writerows(rows)
    print(f'{len(rows)} SO sample points -> {args.out}')


if __name__ == '__main__':
    try:
        main()
    except (OSError, RuntimeError, ValueError, ImportError) as exc:
        raise SystemExit(f'转换失败：{exc}') from exc
