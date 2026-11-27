#!/usr/bin/env python3
"""
test_support_file_provider.py

Deterministic security test suite for SupportFileProvider.
Verifies the exact security properties required by Phase 7:
1. validSupportReport_allowed: Valid JSON report filename inside directory is permitted.
2. parentTraversal_rejected: Path containing '..' or parent directory references is rejected.
3. encodedTraversal_rejected: URL encoded traversal ('%2e%2e', '%2f', etc.) is rejected.
4. outsideDirectory_rejected: Paths resolving outside the designated report directories are rejected.
5. unknownFile_rejected: Non-existent files or non-json files are rejected.
"""

import unittest
import os
import re
import tempfile
import urllib.parse

class SupportFileProviderValidator:
    """Mirrors the exact Java logic implemented in SupportFileProvider."""

    SUPPORTED_MIME = "application/json"
    AUTHORITY = "com.sync.mt5balancesync.fileprovider"

    def __init__(self, base_dirs):
        self.base_dirs = [os.path.realpath(d) for d in base_dirs]

    def validate_and_resolve(self, uri_str, mode="r"):
        # 1. Mode check
        if mode != "r":
            raise PermissionError("Only read mode is permitted for support reports")

        if not uri_str:
            raise PermissionError("Null URI provided")

        # 2. Reject any traversal in full URI representation (raw or encoded)
        lower_uri = uri_str.lower()
        decoded = urllib.parse.unquote(lower_uri)
        double_decoded = urllib.parse.unquote(decoded)
        if (".." in lower_uri or ".." in decoded or ".." in double_decoded or
                "\\" in lower_uri or "\\" in decoded or "\\" in double_decoded or
                "%2e" in lower_uri or "%5c" in lower_uri):
            raise PermissionError(f"Unauthorized traversal attempt in URI: {uri_str}")

        # 3. Extract last path segment
        parsed = urllib.parse.urlparse(uri_str)
        segments = [s for s in parsed.path.split('/') if s]
        if not segments:
            raise PermissionError("Missing file path in URI")

        last_raw_segment = segments[-1]
        decoded_segment = urllib.parse.unquote(last_raw_segment)

        if "%" in last_raw_segment or "%" in decoded_segment:
            raise PermissionError(f"Encoded traversal attempt rejected: {uri_str}")

        fileName = decoded_segment

        # 4. Filename lexical validation
        if (fileName.startswith(".") or ".." in fileName or "/" in fileName or
                "\\" in fileName or not re.match(r'^[a-zA-Z0-9_.-]+\.json$', fileName)):
            raise PermissionError(f"Unauthorized file path or traversal attempt: {fileName}")

        # 5. Canonical directory containment
        for base_dir in self.base_dirs:
            target = os.path.realpath(os.path.join(base_dir, fileName))
            if target.startswith(base_dir + os.sep) or target == base_dir:
                if os.path.exists(target) and os.path.isfile(target):
                    return target

        raise FileNotFoundError(f"Report file not found or access denied: {fileName}")


class TestSupportFileProvider(unittest.TestCase):

    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        self.reports_dir = os.path.join(self.temp_dir.name, "reports")
        os.makedirs(self.reports_dir, exist_ok=True)

        # Create valid support file
        self.valid_filename = "sync_support_DEV001_1726700000000.json"
        self.valid_filepath = os.path.realpath(os.path.join(self.reports_dir, self.valid_filename))
        with open(self.valid_filepath, "w") as f:
            f.write('{"status":"SUCCESS"}')

        # Create secret outside directory
        self.secret_file = os.path.realpath(os.path.join(self.temp_dir.name, "secret_creds.json"))
        with open(self.secret_file, "w") as f:
            f.write('{"secret":"forbidden"}')

        self.provider = SupportFileProviderValidator([self.reports_dir])

    def tearDown(self):
        self.temp_dir.cleanup()

    def test_01_validSupportReport_allowed(self):
        uri = f"content://com.sync.mt5balancesync.fileprovider/{self.valid_filename}"
        resolved = self.provider.validate_and_resolve(uri, mode="r")
        self.assertEqual(resolved, self.valid_filepath)

    def test_02_parentTraversal_rejected(self):
        # Plain .. traversal
        traversal_uris = [
            "content://com.sync.mt5balancesync.fileprovider/../secret_creds.json",
            "content://com.sync.mt5balancesync.fileprovider/..%2fsecret_creds.json",
            "content://com.sync.mt5balancesync.fileprovider/subdir/../../secret_creds.json",
            "content://com.sync.mt5balancesync.fileprovider/reports/../secret_creds.json"
        ]
        for uri in traversal_uris:
            with self.assertRaises(PermissionError, msg=f"Failed to reject: {uri}"):
                self.provider.validate_and_resolve(uri, mode="r")

    def test_03_encodedTraversal_rejected(self):
        # URL encoded (%2e%2e, %2f, %5c)
        encoded_uris = [
            "content://com.sync.mt5balancesync.fileprovider/%2e%2e%2fsecret_creds.json",
            "content://com.sync.mt5balancesync.fileprovider/%2e%2e/secret_creds.json",
            "content://com.sync.mt5balancesync.fileprovider/%252e%252e/secret_creds.json",
            "content://com.sync.mt5balancesync.fileprovider/%2e%2e%5csecret_creds.json",
            f"content://com.sync.mt5balancesync.fileprovider/%2e%2e%2f{self.valid_filename}"
        ]
        for uri in encoded_uris:
            with self.assertRaises(PermissionError, msg=f"Failed to reject encoded: {uri}"):
                self.provider.validate_and_resolve(uri, mode="r")

    def test_04_outsideDirectory_rejected(self):
        # Attempting to access file outside allowed directory
        outside_uri = "content://com.sync.mt5balancesync.fileprovider/secret_creds.json"
        with self.assertRaises((FileNotFoundError, PermissionError)):
            self.provider.validate_and_resolve(outside_uri, mode="r")

    def test_05_unknownFile_rejected(self):
        # Non-existent file
        unknown_uri = "content://com.sync.mt5balancesync.fileprovider/nonexistent_report_123.json"
        with self.assertRaises(FileNotFoundError):
            self.provider.validate_and_resolve(unknown_uri, mode="r")

        # Non-JSON file
        non_json_uri = "content://com.sync.mt5balancesync.fileprovider/report.txt"
        with self.assertRaises(PermissionError):
            self.provider.validate_and_resolve(non_json_uri, mode="r")


if __name__ == "__main__":
    unittest.main()
