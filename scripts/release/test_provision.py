import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import provision


class ProvisionTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.keys = self.root / "source"
        self.keys.mkdir()
        for name in provision.FILES:
            (self.keys / name).write_text(name)

    def test_backup_copies_never_overwrite_mismatches(self):
        targets = [self.root / "a", self.root / "b"]
        provision.backup(self.keys, targets)
        provision.backup(self.keys, targets)
        key = targets[0] / "archive.key"
        key.write_text("changed")
        with self.assertRaises(ValueError):
            provision.backup(self.keys, targets)
        self.assertEqual("changed", key.read_text())
        with self.assertRaises(ValueError):
            provision.backup(self.keys, [targets[1]] * 2)

    def test_repository_rejected(self):
        with self.assertRaises(ValueError):
            provision.outside(provision.ROOT / "signing")

    def test_only_two_signers_reach_protected_environment(self):
        replies = [
            {"can_admins_bypass": False,
             "protection_rules": [{"type": "required_reviewers", "reviewers": [1]}]},
            {"total_count": 2, "branch_policies": [
                {"name": "main", "type": "branch"}, {"name": "v*", "type": "tag"}]},
            [], [],
        ]
        writes = []

        def fake(args, **kwargs):
            if replies:
                return json.dumps(replies.pop(0))
            writes.append((args, kwargs))

        passwords = {name: "private-" + name for name in ("upload", "distribution", "archive")}
        with patch.object(provision, "command", fake), patch.object(provision, "digest", return_value="pin"):
            provision.configure(self.keys, passwords)
        self.assertEqual(11, len(writes))
        self.assertNotIn("private-archive", str(writes))
        for args, kwargs in writes:
            self.assertIn("android-release", args)
            self.assertNotIn("private-", str(args))
            if args[1] == "secret":
                self.assertIn("data", kwargs)

    def test_bypass_fails_before_upload(self):
        with patch.object(provision, "command", return_value='{"protection_rules":[]}') as command:
            with self.assertRaises(ValueError):
                provision.configure(self.keys, {})
            command.assert_called_once()


if __name__ == "__main__":
    unittest.main()
