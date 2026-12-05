"""Integration tests against the real Java HTTP server and a disposable data directory."""
import base64
import concurrent.futures
import json
import os
from pathlib import Path
import re
import socket
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import time
import unittest
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import ProxyHandler, build_opener
from uuid import uuid4


class DemoApiTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory(prefix="metis-test-")
        self.addCleanup(self.directory.cleanup)
        self.opener = build_opener(ProxyHandler({}))
        self.start_server()

    def start_server(self, port="0", data=None):
        environment = {**os.environ, "METIS_DATA": str(data or self.directory.name)}
        environment.pop("LASTRO_PORT", None)
        if port is None:
            environment.pop("METIS_PORT", None)
        else:
            environment["METIS_PORT"] = port
        self.log = tempfile.TemporaryFile(mode="w+t")
        self.addCleanup(self.log.close)
        self.server = subprocess.Popen(
            ["java", "-jar", sys.argv[1]], stdout=self.log, stderr=subprocess.STDOUT,
            env=environment,
        )
        self.addCleanup(self.stop_server, self.server)
        for _ in range(100):
            self.log.seek(0)
            match = re.search(r"localhost:(\d+)", self.log.read())
            if match:
                self.url = f"http://127.0.0.1:{match[1]}"
                return
            if self.server.poll() is not None:
                self.log.seek(0)
                self.fail(self.log.read())
            time.sleep(0.05)
        self.fail("Servidor não iniciou.")

    @staticmethod
    def stop_server(server):
        if server.poll() is None:
            server.terminate()
            server.wait(timeout=5)

    def request(self, path, fields=None, status=200):
        body = None if fields is None else fields.encode() if isinstance(fields, str) else urlencode(fields).encode()
        try:
            with self.opener.open(self.url + path, body, timeout=5) as response:
                self.assertEqual(response.status, status)
                return response.read().decode()
        except HTTPError as error:
            if error.code != status:
                self.fail(f"{path}: esperado {status}, obtido {error.code}: {error.read().decode()}")
            return error.read().decode()

    def api(self, path, fields=None, status=200):
        return json.loads(self.request("/api/" + path, fields, status))

    def add_pix(self, cents, operation, operation_id=None, status=200):
        return self.api("demo/pix", {"id": operation_id or str(uuid4()), "cents": cents, "operation": operation}, status)

    def issue(self, start="2026-06", end="2026-12", status=200):
        return self.api("passports/issue", {"from": start, "to": end}, status)

    def verify(self, document):
        compact = json.dumps(document["payload"], ensure_ascii=False, separators=(",", ":")).encode()
        encoded = base64.b64encode(compact).decode()
        return self.api("passports/verify", "\n".join([document["issuerId"], document["signature"], encoded]))

    def register_account(self, name="Lia Costa", activity="Costura"):
        return self.api("demo/profile", {"name": name, "activity": activity, "cpf": "000.000.001-91"}, status=201)

    def test_zero_balance_persistence_reset_and_static_files(self):
        self.assertEqual(self.api("health")["mode"], "DEMO")
        self.assertIn("<title>Métis", self.request("/"))
        self.assertIn("estimateCredit", self.request("/conta/credit.mjs"))
        initial = self.api("demo/state")
        self.assertEqual(initial["balanceCents"], 0)
        self.assertEqual(initial["entries"], [])
        self.add_pix(10001, "receive", status=409)
        self.register_account()
        self.assertEqual(self.api("demo/state"), initial)
        self.add_pix(1, "supplier", status=409)
        self.add_pix(10001, "receive")
        document = self.issue()
        self.stop_server(self.server)
        self.start_server()
        self.assertEqual(self.api("demo/state")["balanceCents"], 10001)
        self.assertTrue(self.verify(document)["valid"])
        self.assertEqual(self.api("demo/reset", ""), initial)
        self.assertTrue(self.verify(document)["valid"], "Reset não revoga documentos emitidos")

    def test_pix_centavos_saldo_e_idempotencia_concorrente(self):
        self.register_account()
        operation = str(uuid4())
        with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
            receipts = list(pool.map(lambda _: self.add_pix(10001, "receive", operation), range(8)))
        self.assertTrue(all(receipt["balanceCents"] == 10001 for receipt in receipts))
        self.add_pix(10002, "receive", operation, status=409)
        self.add_pix(0, "receive", status=400)
        self.add_pix(10002, "supplier", status=409)
        state = self.add_pix(5533, "supplier")
        self.assertEqual(state["balanceCents"], 4468)
        self.assertEqual(len([row for row in state["entries"] if row["source"] == "BANK"]), 2)

    def test_import_void_and_source_separation(self):
        self.register_account()
        operation = str(uuid4())
        data = {"id": operation, "date": "2026-12-05", "description": "Venda teste fictícia",
                "cents": 3050, "kind": "sale"}
        declared = self.api("demo/manual", data)
        self.assertEqual(declared["balanceCents"], 0)
        self.add_pix(9999, "receive")
        self.add_pix(400, "personal")
        before = self.api("demo/state")
        self.api("demo/import", "", status=503)
        self.api("open-finance/connect", "", status=503)
        self.assertEqual(self.api("demo/state"), before)
        payload = self.issue("2026-12", "2026-12")["payload"]
        month, = payload["monthly"]
        self.assertEqual(payload["entryCount"], 3)
        self.assertTrue(month["partial"])
        self.assertEqual(month["declared"]["salesCents"], 3050)
        self.assertEqual(month["bank"]["salesCents"], 9999)
        self.assertEqual(month["bank"]["drawsCents"], 400)
        self.assertEqual(month["bank"]["costsCents"], 0)
        self.assertEqual(month["imported"]["count"], 0)
        voided = self.api("demo/void", {"id": operation})
        self.assertTrue(next(row for row in voided["entries"] if row["id"] == operation)["voided"])
        self.assertEqual(self.issue("2026-12", "2026-12")["payload"]["entryCount"], 2)

    def test_detects_duplicate_manual_sale_already_received_by_pix(self):
        self.register_account()
        self.add_pix(7777, "receive")
        data = {"id": str(uuid4()), "date": "2026-12-05", "description": "Outra venda fictícia",
                "cents": 7777, "kind": "sale"}
        self.api("demo/manual", data, status=409)
        self.assertEqual(self.issue("2026-12", "2026-12")["payload"]["entryCount"], 1)
        self.api("demo/manual", {**data, "distinctSale": "true"})
        self.assertEqual(self.issue("2026-12", "2026-12")["payload"]["entryCount"], 2)
        self.assertEqual(self.api("demo/state")["balanceCents"], 7777)

    def test_default_port_collision_falls_back_to_a_free_port(self):
        self.stop_server(self.server)
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as busy:
            busy.bind(("127.0.0.1", 8080))
            busy.listen()
            self.start_server(port=None)
            self.assertFalse(self.url.endswith(":8080"))
            self.assertEqual(self.api("health")["status"], "UP")
            self.log.seek(0)
            self.assertIn("Porta padrão 8080 indisponível", self.log.read())

    def test_database_contains_the_rows_used_by_extrato_and_passaporte(self):
        self.register_account(activity="Pães artesanais")
        movement = str(uuid4())
        self.add_pix(8450, "receive", movement)
        database = Path(self.directory.name) / "metis.sqlite3"
        with sqlite3.connect(database) as sql:
            self.assertEqual(sql.execute("SELECT name, activity FROM demo_profile").fetchone(),
                             ("Lia Costa", "Pães artesanais"))
            self.assertEqual(sql.execute(
                "SELECT cents, bank_delta, source FROM ledger_entries WHERE entry_id = ?", (movement,)
            ).fetchone(), (8450, 8450, "BANK"))
            self.assertEqual(sql.execute("SELECT cpf_checked FROM demo_profile").fetchone(), (1,))
            self.assertNotIn("00000000191", "\n".join(sql.iterdump()))
            self.assertNotIn("000.000.001-91", "\n".join(sql.iterdump()))
            self.assertEqual(sql.execute("PRAGMA integrity_check").fetchone(), ("ok",))
        self.assertEqual(self.api("demo/state")["balanceCents"], 8450)
        issued = self.issue("2026-12", "2026-12")
        self.assertEqual(issued["payload"]["monthly"][0]["bank"]["salesCents"], 8450)
        self.assertEqual(issued["payload"]["person"], "Lia Costa (fictícia)")
        self.assertTrue(self.verify(issued)["valid"])

    def test_imports_legacy_files_once_and_preserves_issuer(self):
        self.register_account()
        self.add_pix(14, "receive")
        existing_passport = self.issue()
        self.stop_server(self.server)
        legacy = Path(self.directory.name) / "legacy"
        legacy.mkdir()
        for name in ("issuer-private.pk8", "issuer-public.der"):
            shutil.copyfile(Path(self.directory.name) / name, legacy / name)
        profile_file = legacy / "demo-profile.txt"
        ledger_file = legacy / "demo-ledger.tsv"
        profile_text = "Joana Faísca\nCostura criativa\n"
        profile_file.write_text(profile_text, encoding="utf-8")
        entry_id = str(uuid4())
        description = base64.b64encode("Venda por Pix · amostra".encode()).decode()
        ledger_text = f"{entry_id}\t2026-12-05\t{description}\t10001\tsale\tBANK\t10001\tfalse\n"
        ledger_file.write_text(ledger_text, encoding="utf-8")
        self.start_server(data=legacy)
        self.assertEqual(self.api("demo/profile")["profile"]["name"], "Joana Faísca")
        self.assertTrue(self.verify(existing_passport)["valid"])
        self.assertEqual(self.api("demo/state")["balanceCents"], 134001)
        self.assertEqual(ledger_file.read_text(encoding="utf-8"), ledger_text)
        self.assertEqual(profile_file.read_text(encoding="utf-8"), profile_text)
        self.assertTrue(self.api("demo/profile")["pendingCpf"])
        self.api("demo/profile", {"name": "Joana Faísca", "activity": "Costura criativa", "cpf": "00000000191"})
        signed = self.issue("2026-12", "2026-12")
        self.add_pix(10002, "receive")
        self.stop_server(self.server)
        self.start_server(data=legacy)
        self.assertEqual(self.api("demo/state")["balanceCents"], 144003)
        self.assertTrue(self.verify(signed)["valid"])

    def test_upgrades_sqlite_schema_and_removes_only_synthetic_seed(self):
        self.stop_server(self.server)
        legacy = Path(self.directory.name) / "previous-sqlite"
        legacy.mkdir()
        with sqlite3.connect(legacy / "metis.sqlite3") as sql:
            sql.executescript("""
                CREATE TABLE ledger_metadata (id INTEGER PRIMARY KEY, revision INTEGER NOT NULL);
                INSERT INTO ledger_metadata VALUES (1, 4);
                CREATE TABLE demo_profile (id INTEGER PRIMARY KEY, name TEXT NOT NULL, activity TEXT NOT NULL);
                INSERT INTO demo_profile VALUES (1, 'Lia Costa', 'Costura');
                CREATE TABLE ledger_entries (
                    sequence INTEGER PRIMARY KEY, entry_id TEXT UNIQUE, operation_date TEXT,
                    description TEXT, cents INTEGER, kind TEXT, source TEXT, bank_delta INTEGER, voided INTEGER
                );
                INSERT INTO ledger_entries VALUES (1, 'seed-2026-06-0', '2026-06-05', 'Amostra', 10000, 'sale', 'IMPORTED', 0, 0);
                INSERT INTO ledger_entries VALUES (2, 'bank-operation', '2026-12-05', 'Pix registrado', 3000, 'sale', 'BANK', 3000, 0);
                PRAGMA user_version = 1;
            """)
        self.start_server(data=legacy)
        persisted = self.api("demo/state")
        self.assertEqual(persisted["balanceCents"], 127000)
        self.assertEqual([entry["id"] for entry in persisted["entries"]], ["bank-operation"])
        self.assertTrue(self.api("demo/profile")["pendingCpf"])
        self.api("demo/profile", {"name": "Lia Costa", "activity": "Costura", "cpf": "000.000.001-91"})
        self.assertEqual(self.api("demo/state"), persisted)

    def test_public_site_links_to_account_screens(self):
        landing = self.request("/")
        self.assertIn("Seu trabalho tem história.", landing)
        self.assertIn('href="/abrir-conta"', landing)
        self.assertIn('href="/conta#passaporte"', landing)
        self.assertIn('href="/conta#pix"', landing)
        self.assertIn('name="viewport"', landing)
        self.assertIn("dropdown-panel", self.request("/site/site.css"))
        self.assertIn("Escape", self.request("/site/site.mjs"))
        account = self.request("/conta/")
        self.assertIn('id="profile-form"', account)
        self.assertIn('src="/conta/app.js"', account)
        self.assertIn("accountScreen", self.request("/conta/routes.mjs"))
        self.assertIn("/api/demo/state", self.request("/conta/app.js"))
        self.request("/site/missing.css", status=404)

    def test_public_opening_and_demo_account_access(self):
        self.assertIn('name="cpf"', self.request("/abrir-conta"))
        self.assertIn('id="profile-cpf"', self.request("/conta"))
        self.assertIn("/api/demo/profile", self.request("/site/abrir-conta.mjs"))
        self.assertIn('id="guidance-title"', self.request("/orientacoes?tema=telefones"))
        valid = {"agency": "0001", "account": "000001-9"}
        self.api("demo/access", valid, status=409)
        self.api("demo/access", {"agency": "xyz", "account": "000001-9"}, status=400)
        self.api("demo/access", {"agency": "0002", "account": "000001-9"}, status=404)
        self.register_account()
        self.assertEqual(self.api("demo/access", valid), {"available": True})
        self.assertEqual(self.api("demo/access", {**valid, "account": "0000019"}), {"available": True})

    def test_registration_persists_and_feeds_signed_passport(self):
        self.assertIn("Cadastro demonstrativo", self.request("/conta"))
        self.assertIn("/api/demo/profile", self.request("/conta/profile.mjs"))
        self.assertFalse(self.api("demo/profile")["registered"])
        self.issue(status=409)
        fields = {"name": "  Joana Açucena  ", "activity": "Confeitaria artesanal", "cpf": "00000000191"}
        expected = {"registered": True, "profile": {"name": fields["name"].strip(), "activity": fields["activity"]}}
        self.assertEqual(self.api("demo/profile", fields, status=201), expected)
        self.assertEqual(self.api("demo/profile", fields), expected)
        self.assertEqual(self.api("demo/profile"), expected)
        self.add_pix(1200, "receive")
        self.stop_server(self.server)
        self.start_server()
        self.assertEqual(self.api("demo/profile"), expected)
        issued = self.issue()
        self.assertEqual(issued["payload"]["person"], "Joana Açucena (fictícia)")
        self.assertEqual(issued["payload"]["activity"], fields["activity"])
        self.assertTrue(self.verify(issued)["valid"])
        self.api("demo/reset", "")
        self.assertEqual(self.api("demo/state")["balanceCents"], 0)
        self.assertEqual(self.api("demo/profile"), expected)

    def test_registration_validation_and_concurrent_conflict(self):
        self.api("demo/profile", {"name": "Lia Costa", "activity": "Costura"}, status=400)
        self.api("demo/profile", {"name": "Lia Costa", "activity": "Costura", "cpf": "11111111111"}, status=400)
        self.api("demo/profile", {"name": " ", "activity": "Confeitaria"}, status=400)
        self.api("demo/profile", {"name": "Joana\nAlves", "activity": "Confeitaria"}, status=400)
        self.api("demo/profile", {"name": "Joana Alves", "activity": "a" * 81}, status=400)
        self.assertFalse(self.api("demo/profile")["registered"])

        def register(name):
            fields = {"name": name, "activity": "Confeitaria", "cpf": "000.000.001-91"}
            try:
                with self.opener.open(self.url + "/api/demo/profile", urlencode(fields).encode(), timeout=5) as response:
                    return response.status, name
            except HTTPError as error:
                return error.code, name

        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            results = sorted(pool.map(register, ["Joana Alves", "Lia Dias"]))
        self.assertEqual([status for status, _ in results], [201, 409])
        self.assertEqual(self.api("demo/profile")["profile"]["name"], results[0][1])

    def test_document_verification_and_period(self):
        self.register_account()
        self.issue("2026-12", "2026-12", status=400)
        self.issue("2026-11", "2026-10", status=400)
        self.api("passports/issue", '{"type":"LASTRO-DEMO","balance":999999}', status=400)
        self.api("demo/manual", {"id": str(uuid4()), "date": "2026-11-15", "description": "Costura teste", "cents": 3200, "kind": "sale"})
        document = self.issue("2026-11", "2026-11")
        snapshot = document["payload"]
        self.assertEqual(snapshot["monthly"][0]["declared"]["salesCents"], 3200)
        self.assertEqual(snapshot["entryCount"], 1)
        self.assertEqual(snapshot["schemaVersion"], 1)
        self.assertNotEqual(snapshot["id"], self.issue()["payload"]["id"])
        self.assertTrue(self.verify(document)["valid"])
        self.assertFalse(self.verify({**document, "issuerId": "0" * 64})["valid"])
        self.assertFalse(self.verify({**document, "signature": "wrong"})["valid"])
        self.assertFalse(self.verify({**document, "payload": {**snapshot, "person": "Documento adulterado"}})["valid"])
        self.assertFalse(self.verify({**document, "payload": {**snapshot, "schemaVersion": 2}})["valid"])


if __name__ == "__main__":
    if len(sys.argv) != 2 or not Path(sys.argv[1]).is_file():
        raise SystemExit("Uso: python tests/api_test.py caminho/para/metis-demo.jar")
    unittest.main(argv=[sys.argv[0]], verbosity=2)
