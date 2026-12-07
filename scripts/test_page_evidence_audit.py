import hashlib
import unittest

from page_evidence_audit import PLATFORMS, audit


def sample(kind, n, platform="bilibili", version="test-v1", origin="user_attested"):
    return {
        "platform": platform,
        "version": version,
        "kind": kind,
        "fingerprint": hashlib.sha256(str(n).encode()).hexdigest(),
        "origin": origin,
        "reviewed": True,
    }


def complete(platform="bilibili", version="test-v1", origin="user_attested"):
    return [
        sample(kind, n, platform, version, origin)
        for n, kind in enumerate(["video"] * 3 + sorted(PLATFORMS[platform]))
    ]


class PageEvidenceAuditTest(unittest.TestCase):
    def test_all_four_manifests_only_become_ready_for_review(self):
        for platform in PLATFORMS:
            result = audit(complete(platform), platform, "test-v1")
            self.assertTrue(result["ready_for_human_evidence_review"])
            self.assertFalse(result["runtime_approved"])

    def test_phase_one_exact_scope_and_deferred_manifest(self):
        self.assertEqual(set(PLATFORMS), {"douyin", "kuaishou", "bilibili", "xiaohongshu"})
        with self.assertRaises(ValueError):
            audit([], "wechat_channels", "test-v1")
        with self.assertRaises(ValueError):
            audit([sample("video", 1, "wechat_channels")], "bilibili", "test-v1")

    def test_synthetic_never_counts_as_real_evidence(self):
        result = audit(complete(origin="synthetic"), "bilibili", "test-v1")
        self.assertFalse(result["ready_for_human_evidence_review"])
        self.assertEqual(result["user_attested_positive"], 0)
        self.assertGreater(result["synthetic_excluded"], 0)

    def test_other_version_does_not_count(self):
        result = audit(complete(version="old"), "bilibili", "test-v1")
        self.assertFalse(result["ready_for_human_evidence_review"])

    def test_duplicate_does_not_increase_count(self):
        samples = [sample("video", 1)] * 3
        self.assertEqual(audit(samples, "bilibili", "test-v1")["user_attested_positive"], 1)

    def test_conflicting_labels_fail_closed(self):
        samples = complete()
        samples.append(sample("chat", 0))
        result = audit(samples, "bilibili", "test-v1")
        self.assertEqual(result["conflicts"], 1)
        self.assertFalse(result["ready_for_human_evidence_review"])

    def test_missing_chat_negative_blocks_review(self):
        samples = [item for item in complete() if item["kind"] != "chat"]
        result = audit(samples, "bilibili", "test-v1")
        self.assertIn("chat", result["missing_negative_kinds"])
        self.assertFalse(result["ready_for_human_evidence_review"])

    def test_unreviewed_sample_does_not_count(self):
        samples = complete()
        samples[0]["reviewed"] = False
        self.assertFalse(audit(samples, "bilibili", "test-v1")["ready_for_human_evidence_review"])

    def test_raw_text_and_unknown_kind_are_rejected(self):
        item = sample("video", 1)
        item["raw_text"] = "private example"
        with self.assertRaises(ValueError):
            audit([item], "bilibili", "test-v1")
        item = sample("invalid", 1)
        with self.assertRaises(ValueError):
            audit([item], "bilibili", "test-v1")


if __name__ == "__main__":
    unittest.main()
