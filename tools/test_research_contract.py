"""tools/check_research.py accepts a valid package v1 and rejects each broken kind (docs/ADDING_A_VENDOR.md)."""
import json
import tempfile
import unittest
from pathlib import Path

import check_research as cr

EVIDENCE = {"evidence": ["Foo.bar"], "status": "read"}

VALID = {
    "FINDINGS.md": "# Acme\n\nApp 1.0, package com.acme.\n",
    "PROTOCOL.md": "# Protocol\n\nFrame: 55 aa len cmd payload.\n",
    "settings.md": "| Screen | Label | Read | Write |\n| --- | --- | --- | --- |\n| Noise | ANC | 01 | 02 |\n",
    "OPEN.md": "- blocked: server table; checked: the list request needs no sign-in and holds names only\n",
    "models.json": {"models": [{"name": "Acme One", "kind": "earbuds", "bluetooth_names": ["Acme One"], **EVIDENCE}]},
    "commands.json": {"commands": [
        {"id": "anc:get", "name": "GET_ANC", "direction": "read", "payload": "empty", "reply": "mode u8", **EVIDENCE},
        {"id": "anc:set", "name": "SET_ANC", "direction": "write", "payload": "mode u8", **EVIDENCE},
        {"id": "reset", "name": "FACTORY_RESET", "direction": "write", "never_send": True, **EVIDENCE},
    ]},
    "controls.json": {"controls": [{"id": "anc", "kind": "choice", "label": "Noise control", "read": ["anc:get"], "write": ["anc:set"],
                                    "values": {"0": "Off", "1": "On"}, "models": "all", **EVIDENCE}]},
    "routing.json": {"identification": "The app matches the Bluetooth name.", "products": [
        {"name": "Acme One", "transport": ["ble"], "protocol": "gaia3", "identify": {"via": "name", "bluetooth_names": ["Acme One"]}, **EVIDENCE}]},
    "vectors.json": {"vectors": [{"name": "anc read", "input": {}, "bytes": "55aa0101", **EVIDENCE}]},
}


def package(**changes):
    folder = Path(tempfile.mkdtemp())
    for name, content in {**VALID, **changes}.items():
        if content is None:
            continue
        (folder / name).write_text(content if isinstance(content, str) else json.dumps(content), encoding="utf-8")
    files, _ = cr.load(folder, None)
    return cr.check(files)


def errors(**changes):
    return [i["message"] for i in package(**changes).errors]


class ResearchContract(unittest.TestCase):
    def test_a_valid_package_has_no_error(self):
        self.assertEqual([], errors())

    def test_missing_v1_files_are_errors(self):
        self.assertTrue(any("controls.json" in m or "missing" in m for m in errors(**{"controls.json": None})))

    def test_pasted_code_keys_and_addresses_are_refused(self):
        self.assertTrue(errors(**{"PROTOCOL.md": "import android.os.Bundle;\n"}))
        self.assertTrue(errors(**{"PROTOCOL.md": "api_key = abcdef123456789\n"}))
        self.assertTrue(errors(**{"FINDINGS.md": "device 00:11:22:33:44:55\n"}))

    def test_blocked_needs_checked(self):
        self.assertTrue(errors(**{"OPEN.md": "- blocked: needs a recording\n"}))

    def test_rows_need_evidence_and_status(self):
        bad = json.loads(json.dumps(VALID["commands.json"]))
        bad["commands"][0].pop("evidence")
        self.assertTrue(errors(**{"commands.json": bad}))
        bad = json.loads(json.dumps(VALID["commands.json"]))
        bad["commands"][0]["status"] = "guess"
        self.assertTrue(errors(**{"commands.json": bad}))

    def test_a_dangerous_write_must_say_never_send(self):
        bad = json.loads(json.dumps(VALID["commands.json"]))
        bad["commands"][2].pop("never_send")
        self.assertTrue(any("never_send" in m for m in errors(**{"commands.json": bad})))

    def test_unresolved_labels_in_a_layout_are_errors(self):
        bad = json.loads(json.dumps(VALID["commands.json"]))
        bad["commands"][0]["payload"] = "gesture order; labels require UI table"
        self.assertTrue(any("unresolved" in m for m in errors(**{"commands.json": bad})))

    def test_controls_need_labels_and_value_tables(self):
        self.assertTrue(errors(**{"controls.json": {"controls": [{"id": "x", "kind": "choice", "label": "X", "values": {}, "models": "all", **EVIDENCE}]}}))
        gestures = {"controls": [{"id": "touch", "kind": "gesture_map", "label": "Touch", "slots": [{"label": ""}], "actions": {"0": "None"}, "models": "all", **EVIDENCE}]}
        self.assertTrue(errors(**{"controls.json": gestures}))

    def test_a_control_may_not_name_a_command_that_does_not_exist(self):
        bad = json.loads(json.dumps(VALID["controls.json"]))
        bad["controls"][0]["write"] = ["nope"]
        self.assertTrue(any("not in commands.json" in m for m in errors(**{"controls.json": bad})))

    def test_every_product_needs_a_route_and_a_way_to_identify_it(self):
        bad = json.loads(json.dumps(VALID["routing.json"]))
        bad["products"][0]["identify"] = {}
        self.assertTrue(any("identify" in m for m in errors(**{"routing.json": bad})))

    def test_vectors_are_hex(self):
        self.assertTrue(errors(**{"vectors.json": {"vectors": [{"name": "x", "bytes": "zz", **EVIDENCE}]}}))

    def test_the_gap_prompt_names_each_file(self):
        report = package(**{"OPEN.md": "- blocked: x\n"})
        text = cr.prompt(report, "acme")
        self.assertIn("OPEN.md", text)
        self.assertIn("check_research.py", text)


class ResearchGaps(unittest.TestCase):
    """The gaps the realme package showed (owner, 2026-12-09): they are warnings, so the contributor's model is asked for them."""

    def warnings(self, **changes):
        return [i["message"] for i in package(**changes).items if i["severity"] == "warn"]

    def test_models_without_product_ids_or_features_are_asked_for(self):
        w = self.warnings()
        self.assertTrue(any("product_ids" in m for m in w), w)
        self.assertTrue(any("features" in m for m in w), w)

    def test_a_model_with_ids_and_features_is_not(self):
        model = {"name": "Acme One", "kind": "earbuds", "bluetooth_names": ["Acme One"], "product_ids": ["010203"], "features": ["noise", "eq"], **EVIDENCE}
        w = self.warnings(**{"models.json": {"models": [model]}})
        self.assertFalse(any("product_ids" in m or "features" in m for m in w), w)

    def test_a_runtime_product_id_is_accepted_with_its_source(self):
        model = {"name": "Acme One", "kind": "earbuds", "bluetooth_names": ["Acme One"], "product_id_source": "read from 0x0103 at run time", "features": ["noise", "eq"], **EVIDENCE}
        self.assertFalse(any("product_ids" in m for m in self.warnings(**{"models.json": {"models": [model]}})))

    def test_an_inferred_value_table_is_asked_to_be_read(self):
        controls = json.loads(json.dumps(VALID["controls.json"]))
        controls["controls"][0]["status"] = "inferred"
        self.assertTrue(any("inferred" in m for m in self.warnings(**{"controls.json": controls})))

    def test_a_routed_family_that_is_not_described_is_asked_for(self):
        routing = json.loads(json.dumps(VALID["routing.json"]))
        routing["products"].append({"name": "Acme Old", "transport": ["classic"], "protocol": "acme-simple", "identify": {"via": "name"}, **EVIDENCE})
        w = self.warnings(**{"routing.json": routing})
        self.assertTrue(any("acme-simple" in m for m in w), w)
        self.assertFalse(any("acme-simple" in m for m in self.warnings(**{"routing.json": routing, "OPEN.md": "- blocked: acme-simple framing; checked: the app holds only its name\n"})))

    def test_findings_and_commands_must_agree_on_the_count(self):
        self.assertTrue(any("commands" in m for m in self.warnings(**{"FINDINGS.md": "# Acme\n\n22 commands were read.\n"})))

    def test_a_pull_requests_layout_is_read_from_docs_and_data(self):
        root = Path(tempfile.mkdtemp())
        research = root / "data" / "acme" / "research"
        docs = root / "docs" / "acme"
        research.mkdir(parents=True)
        docs.mkdir(parents=True)
        for name, content in VALID.items():
            target = docs if name.endswith(".md") else research
            (target / name).write_text(content if isinstance(content, str) else json.dumps(content), encoding="utf-8")
        files, _ = cr.load(research, None)
        self.assertEqual([], cr.check(files).errors)


if __name__ == "__main__":
    unittest.main()
