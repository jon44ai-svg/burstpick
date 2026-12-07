#!/usr/bin/env python3
import pathlib

D = pathlib.Path(__file__).parent
plan = (D/"plan.md").write_text(
    (D/"part1.md").read_text() + "\n\n" + (D/"part2.md").read_text() + "\n\n" + (D/"part3.md").read_text() + "\n\n" + (D/"part4.md").read_text()
)
print("assembled plan.md:", plan.stat().st_size, "bytes")