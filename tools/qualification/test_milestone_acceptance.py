import csv
import json
from pathlib import Path
import re
import unittest


class MilestoneTableTest(unittest.TestCase):
    def test_evidence_registers_use_the_same_external_gates(self):
        docs = Path(__file__).resolve().parents[2] / "docs"
        markdown = (docs / "MILESTONES.md").read_text()
        backlog = json.loads((docs / "TASK_BACKLOG.json").read_text())["milestones"]
        with (docs / "QUALIFICATION_MATRIX.csv").open(newline="") as source:
            matrix = list(csv.DictReader(source))

        self.assertEqual(len(matrix), len({row["id"] for row in matrix}))
        self.assertTrue(all(None not in row and None not in row.values() for row in matrix))
        display = dict(re.findall(r"^\| (M\d\d) \| [^|]+ \| (\w+) \|", markdown, re.M))
        self.assertEqual({row["id"]: row["status"] for row in backlog}, display)

        machine = {check["id"]: (row["id"], check["status"], check["unblock"])
                   for row in backlog for check in row.get("external_checks", [])}
        qualification = {row["id"]: (row["milestone"], row["status"], row["evidence"])
                         for row in matrix if row["backend"] == "external acceptance"}
        self.assertEqual(machine, qualification)
        visible = {key: (status, requirement.strip()) for key, status, requirement in
                   re.findall(r"^\| (EXT\w+) \| [^|]+ \| (\w+) \| ([^|]+)\|", markdown, re.M)}
        self.assertEqual({key: value[1:] for key, value in machine.items()}, visible)
        self.assertTrue(all(value[2].strip() for value in machine.values()))
