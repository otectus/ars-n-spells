import unittest

from verify_gametest_log import verify


class GameTestEvidenceTests(unittest.TestCase):
    LOG = """[INFO] All 88 required tests passed :)
[INFO] ANS-GAMETEST executed=53 skipped=10 byMod={ars_zero=7, toomanyglyphs=3}
[INFO] ANS-PROFILE mod=irons_spellbooks expected=present version=1.20.1-3.15.0
[INFO] ANS-PROFILE mod=ars_zero expected=absent version=<absent>
"""

    def check(self, log):
        return verify(log, required=88, executed=53, skipped=10,
                      present=["irons_spellbooks"], absent=["ars_zero"])

    def test_completed_expected_profile(self):
        self.assertEqual([], self.check(self.LOG))

    def test_zero_exit_boot_failure_cannot_pass(self):
        self.assertTrue(self.check("Failed to decode world\nBUILD SUCCESSFUL"))

    def test_missing_completion_report_cannot_pass(self):
        self.assertTrue(self.check(self.LOG.replace("All 88 required tests passed :)", "")))

    def test_mass_optional_skip_cannot_pass(self):
        self.assertTrue(self.check(self.LOG.replace("executed=53 skipped=10", "executed=1 skipped=62")))

    def test_missing_requested_mod_cannot_pass(self):
        self.assertTrue(self.check(self.LOG.replace("version=1.20.1-3.15.0", "version=<absent>")))

    def test_stale_or_concatenated_evidence_cannot_pass(self):
        self.assertTrue(self.check(self.LOG + self.LOG))

    def test_hidden_required_failure_cannot_pass(self):
        self.assertTrue(self.check(self.LOG + "1 required tests failed"))

    def test_changed_required_inventory_needs_review(self):
        self.assertTrue(self.check(self.LOG.replace("All 88", "All 87")))

    def test_shutdown_stack_overflow_fails_after_pass(self):
        self.assertTrue(self.check(self.LOG + "[Server/INFO] Stopping server\njava.lang.StackOverflowError"))

    def test_profile_requires_completed_shutdown_with_no_errors(self):
        def check(log):
            return verify(log, required=88, executed=53, skipped=10, require_shutdown=True,
                          versions={"irons_spellbooks": "1.20.1-3.15.0"},
                          scenarios={"PaymentTests#fault": "executed"})
        passed = self.LOG + "ANS-SCENARIO id=PaymentTests#fault verdict=executed\n"
        self.assertTrue(check(passed))
        passed += "[Server thread/INFO] Stopping server\n[Server thread/INFO] ANS-GAMETEST shutdown=complete\n"
        self.assertEqual([], check(passed))
        self.assertTrue(check(passed + "[Thread-1/ERROR] Error in watcher"))
        self.assertTrue(check(passed.replace("1.20.1-3.15.0", "1.20.1-3.16.4")))

    def test_upstream_missing_recipe_is_not_ans_failure(self):
        self.assertEqual([], self.check(self.LOG + "Unknown item 'minecraft:wind_charge'"))


if __name__ == "__main__":
    unittest.main()
