"""python make_visit_list.py --register household_register.csv --as-of 2026-10-26 --out H5_visit_list.csv"""
import argparse, sys
sys.path.insert(0, '.')
from h5engine.visit import VisitPlanner, parse_date, read_register, write_visit_list
ap = argparse.ArgumentParser()
ap.add_argument('--register', required=True); ap.add_argument('--as-of', required=True); ap.add_argument('--out', required=True)
a = ap.parse_args()
rows = read_register(a.register)
items = VisitPlanner(parse_date(a.as_of)).plan(rows)
write_visit_list(items, a.out)
from collections import Counter
print(len(rows), 'members ->', len(items), 'items;', dict(Counter(i.status for i in items)), dict(Counter(i.priority for i in items)))
