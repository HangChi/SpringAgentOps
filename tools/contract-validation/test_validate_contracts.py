import unittest

from jsonschema import Draft202012Validator

from validate_contracts import ContractValidationError, validate_schema_vectors


class ValidateSchemaVectorsTest(unittest.TestCase):

    def test_rejects_case_when_expected_violation_is_not_observed(self) -> None:
        validator = Draft202012Validator({
            "type": "object",
            "required": ["name"],
        })
        cases = [{
            "name": "wrong-expectation",
            "mutations": [],
            "expectedKeyword": "type",
            "expectedPath": "",
        }]

        with self.assertRaisesRegex(
                ContractValidationError,
                "Schema-negative case wrong-expectation did not produce"):
            validate_schema_vectors({}, validator, cases)


if __name__ == "__main__":
    unittest.main()
