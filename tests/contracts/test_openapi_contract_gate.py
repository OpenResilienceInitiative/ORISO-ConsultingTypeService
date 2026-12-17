import os
from pathlib import Path
import subprocess
import tempfile
import unittest

import yaml


ROOT = Path(__file__).resolve().parents[2]


class OpenApiContractGateTest(unittest.TestCase):
    def test_consumer_gate_propagates_oasdiff_failure(self):
        gate = ROOT / "scripts/contracts/verify-consumer-contract.sh"
        with tempfile.TemporaryDirectory() as temp_dir:
            temp = Path(temp_dir)
            provider_root = temp / "provider"
            provider_root.mkdir()
            (provider_root / "provider.yaml").write_text("openapi: 3.0.3\n")
            consumer = temp / "consumer.yaml"
            consumer.write_text("openapi: 3.0.3\n")

            fake_redocly = temp / "redocly"
            fake_redocly.write_text(
                "#!/usr/bin/env bash\n"
                'cp "$2" "$4"\n'
            )
            fake_redocly.chmod(0o755)

            fake_oasdiff = temp / "oasdiff"
            fake_oasdiff.write_text("#!/usr/bin/env bash\nexit 23\n")
            fake_oasdiff.chmod(0o755)

            env = os.environ.copy()
            env["REDOCLY_BIN"] = str(fake_redocly)
            env["REDOCLY_VERSION"] = "test"
            env["OASDIFF_BIN"] = str(fake_oasdiff)
            result = subprocess.run(
                [gate, consumer, provider_root, "provider.yaml"],
                cwd=ROOT,
                env=env,
                check=False,
            )

        self.assertEqual(23, result.returncode)

    def test_workflow_pins_tools_and_publishes_provider_artifact(self):
        workflow = (
            ROOT / ".github/workflows/openapi-contracts.yml"
        ).read_text()
        self.assertIn("REDOCLY_VERSION: 2.40.0", workflow)
        self.assertIn("OASDIFF_VERSION: v1.17.0", workflow)
        self.assertIn("name: openapi provider and consumer contracts", workflow)
        self.assertIn("actions/upload-artifact@v4", workflow)
        self.assertIn("provider-contracts-${{ github.sha }}", workflow)
        self.assertIn("repository: OpenResilienceInitiative/ORISO-TenantService", workflow)
        self.assertNotIn("continue-on-error:", workflow)
        self.assertIn("permissions:\n  contents: read", workflow)
        self.assertEqual(
            workflow.count("uses: actions/checkout@v6"),
            workflow.count("persist-credentials: false"),
        )
        self.assertIn("d4f3686e6136611846154db45be5990214a3538a", workflow)

    def test_tenant_contract_is_checked_as_a_consumer_dependency(self):
        workflow = (
            ROOT / ".github/workflows/openapi-contracts.yml"
        ).read_text()
        self.assertIn("services/tenantservice.yaml", workflow)
        self.assertIn(".providers/tenant", workflow)
        self.assertIn("api/tenantservice.yaml", workflow)

    def test_topic_text_and_url_schemas_use_valid_string_formats(self):
        provider = yaml.safe_load((ROOT / "api/topicservice.yml").read_text())
        schemas = provider["components"]["schemas"]

        self.assertNotIn("format", schemas["WelcomeMessage"])
        self.assertNotIn("format", schemas["FallBackUrl"])

    def test_batch_is_a_bounded_authenticated_projection_of_the_topic_contract(self):
        spec = yaml.safe_load((ROOT / "api/topicservice.yml").read_text())
        route = "/topic/batch/tenants"
        self.assertIn(route, spec["paths"])
        operation = spec["paths"][route]["get"]
        self.assertEqual([{"bearerAuth": []}], operation["security"])
        self.assertEqual(
            "bearer", spec["components"]["securitySchemes"]["bearerAuth"]["scheme"]
        )
        self.assertTrue({200, 400, 401, 403}.issubset(operation["responses"]))
        ids = next(p for p in operation["parameters"] if p["name"] == "tenantIds")
        self.assertEqual("query", ids["in"])
        self.assertTrue(ids["required"])
        self.assertEqual("form", ids["style"])
        self.assertFalse(ids["explode"])
        self.assertEqual(1, ids["schema"]["minItems"])
        self.assertEqual(100, ids["schema"]["maxItems"])
        self.assertEqual(1, ids["schema"]["items"]["minimum"])
        schemas = spec["components"]["schemas"]
        fields = schemas["TenantTopicDTO"]["properties"]
        self.assertEqual({"id", "name", "description", "internalIdentifier", "status"}, set(fields))
        for name, field in fields.items():
            original = schemas["TopicDTO"]["properties"][name]
            self.assertEqual(original["type"], field["type"])
            self.assertEqual(original.get("format"), field.get("format"))

    def test_consulting_type_lookup_documents_absence_without_a_response_body(self):
        spec = yaml.safe_load((ROOT / "api/consultingtypeservice.yml").read_text())
        lookup = spec["paths"]["/consultingtypes/bytenant/{tenantId}/full"]["get"]
        responses = lookup["responses"]
        self.assertIn("application/json", responses[200]["content"])
        self.assertIn(204, responses)
        self.assertNotIn("content", responses[204])

    def test_hal_page_size_documents_the_enforced_server_limit(self):
        spec = yaml.safe_load((ROOT / "api/consultingtypeadminservice.yml").read_text())
        operation = spec["paths"]["/consultingtypeadmin/consultingtypes"]["get"]
        per_page = next(p for p in operation["parameters"] if p["name"] == "perPage")
        self.assertEqual(1000, per_page["schema"].get("x-server-maximum"))
        self.assertIn(400, operation["responses"])

    def test_reviewed_contract_correction_uses_a_narrow_err_allowlist(self):
        gate = (
            ROOT / "scripts/contracts/verify-provider-compatibility.sh"
        ).read_text()
        workflow = (
            ROOT / ".github/workflows/openapi-contracts.yml"
        ).read_text()
        allowlist = (
            ROOT / "contracts/topic-format-correction-96.md"
        ).read_text()

        self.assertIn("--err-ignore", gate)
        self.assertIn("contracts/topic-format-correction-96.md", workflow)
        entries = [
            line for line in allowlist.splitlines()
            if line.startswith(("GET ", "POST ", "PUT "))
        ]
        self.assertEqual(14, len(entries))
        self.assertIn(
            "https://github.com/OpenResilienceInitiative/"
            "ORISO-ConsultingTypeService/issues/96",
            allowlist,
        )

    def test_settings_security_requirements_name_a_defined_scheme(self):
        # The bundler does not lint, so a dangling scheme reference would ship unnoticed.
        provider = yaml.safe_load(
            (ROOT / "api/applicationsettingsservice.yml").read_text()
        )
        defined = set(provider["components"].get("securitySchemes", {}))
        for path, operations in provider["paths"].items():
            for method, operation in operations.items():
                for requirement in operation.get("security", []):
                    with self.subTest(path=path, method=method):
                        self.assertLessEqual(set(requirement), defined)

    def test_dpa_signing_mail_removal_is_allowlisted_exactly_once(self):
        workflow = (
            ROOT / ".github/workflows/openapi-contracts.yml"
        ).read_text()
        allowlist = (ROOT / "contracts/dpa-signing-mail-removal.md").read_text()
        provider = yaml.safe_load(
            (ROOT / "api/applicationsettingsservice.yml").read_text()
        )

        self.assertIn("contracts/dpa-signing-mail-removal.md", workflow)
        entries = [line for line in allowlist.splitlines() if line.startswith("POST ")]
        self.assertEqual(
            [
                "POST /settingsadmin/dpa-signing-emails"
                " api path removed without deprecation",
                "POST /settingsadmin/dpa-signing-emails/preview"
                " api path removed without deprecation",
            ],
            entries,
        )
        self.assertFalse(
            [path for path in provider["paths"] if "dpa-signing" in path]
        )

    def test_provider_gate_merges_every_allowlist(self):
        gate = ROOT / "scripts/contracts/verify-provider-compatibility.sh"
        with tempfile.TemporaryDirectory() as temp_dir:
            temp = Path(temp_dir)
            for side in ("base", "head"):
                (temp / side).mkdir()
                (temp / side / "provider.yaml").write_text("openapi: 3.0.3\n")
            first = temp / "first.md"
            first.write_text("GET /first reviewed\n")
            second = temp / "second.md"
            second.write_text("POST /second reviewed\n")
            captured = temp / "captured.txt"

            fake_oasdiff = temp / "oasdiff"
            fake_oasdiff.write_text(
                "#!/usr/bin/env bash\n"
                'while [[ "$#" -gt 0 ]]; do\n'
                '  if [[ "$1" == "--err-ignore" ]]; then cat "$2" > "' + "${CAPTURE}" + '"; fi\n'
                "  shift\n"
                "done\n"
            )
            fake_oasdiff.chmod(0o755)

            env = os.environ.copy()
            env["OASDIFF_BIN"] = str(fake_oasdiff)
            env["CAPTURE"] = str(captured)
            result = subprocess.run(
                [gate, temp / "base", temp / "head", first, second],
                cwd=ROOT,
                env=env,
                check=False,
            )

            self.assertEqual(0, result.returncode)
            merged = captured.read_text()
        self.assertIn("GET /first reviewed", merged)
        self.assertIn("POST /second reviewed", merged)

    def test_contract_gate_tests_are_executed_by_ci(self):
        # A gate assertion that never runs protects nothing. Without a job that
        # invokes pytest, this file can drift away from the workflow and the
        # scripts it describes while every check stays green.
        workflow = (ROOT / ".github/workflows/openapi-contracts.yml").read_text()

        self.assertIn("contract-gate-tests:", workflow)
        self.assertIn("python -m pytest -q tests/contracts", workflow)


if __name__ == "__main__":
    unittest.main()
