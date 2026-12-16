import unittest

from verify_gametest_log import verify


def build_scenarios(executed: int, skipped: int, named: dict[str, str] | None = None) -> list[str]:
    named = dict(named or {})
    lines = []
    exec_needed = executed - sum(1 for v in named.values() if v == "executed")
    skip_needed = skipped - sum(1 for v in named.values() if v == "skipped")
    for test_id, verdict in named.items():
        lines.append(f"[INFO] ANS-SCENARIO id={test_id} verdict={verdict}")
    for i in range(exec_needed):
        lines.append(f"[INFO] ANS-SCENARIO id=Suite#exec_{i} verdict=executed")
    for i in range(skip_needed):
        lines.append(f"[INFO] ANS-SCENARIO id=Suite#skip_{i} verdict=skipped")
    return lines


def make_log(
    *,
    required: int = 88,
    executed: int = 53,
    skipped: int = 10,
    present: dict[str, str] | None = None,
    absent: list[str] | tuple[str, ...] = ("ars_zero",),
    named_scenarios: dict[str, str] | None = None,
    scenario_lines: list[str] | None = None,
    pre_completion_lines: list[str] | None = None,
    include_shutdown: bool = False,
) -> str:
    present = {"irons_spellbooks": "1.20.1-3.15.0"} if present is None else present
    lines = list(pre_completion_lines or [])
    for mod, version in present.items():
        lines.append(f"[INFO] ANS-PROFILE mod={mod} expected=present version={version}")
    for mod in absent:
        lines.append(f"[INFO] ANS-PROFILE mod={mod} expected=absent version=<absent>")
    lines.append(f"[INFO] All {required} required tests passed :)")
    if scenario_lines is not None:
        lines.extend(scenario_lines)
    else:
        lines.extend(build_scenarios(executed, skipped, named_scenarios))
    lines.append(f"[INFO] ANS-GAMETEST executed={executed} skipped={skipped} byMod={{ars_zero=7, toomanyglyphs=3}}")
    if include_shutdown:
        lines.append("[Server thread/INFO] Stopping server")
        lines.append("[Server thread/INFO] ANS-GAMETEST shutdown=complete")
    return "\n".join(lines) + "\n"


class GameTestEvidenceTests(unittest.TestCase):
    LOG = make_log()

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
        bad = make_log(executed=1, skipped=62)
        self.assertTrue(self.check(bad))

    def test_missing_requested_mod_cannot_pass(self):
        self.assertTrue(self.check(self.LOG.replace("version=1.20.1-3.15.0", "version=<absent>")))

    def test_stale_or_concatenated_evidence_cannot_pass(self):
        self.assertTrue(self.check(self.LOG + self.LOG))

    def test_hidden_required_failure_cannot_pass(self):
        self.assertTrue(self.check(self.LOG + "1 required tests failed\n"))

    def test_changed_required_inventory_needs_review(self):
        self.assertTrue(self.check(self.LOG.replace("All 88", "All 87")))

    def test_shutdown_stack_overflow_fails_after_pass(self):
        self.assertTrue(self.check(self.LOG + "[Server/INFO] Stopping server\njava.lang.StackOverflowError\n"))

    def test_profile_requires_completed_shutdown_with_no_errors(self):
        def check(log):
            return verify(log, required=88, executed=53, skipped=10, require_shutdown=True,
                          versions={"irons_spellbooks": "1.20.1-3.15.0"},
                          scenarios={"PaymentTests#fault": "executed"})

        no_shutdown = make_log(named_scenarios={"PaymentTests#fault": "executed"}, absent=(), include_shutdown=False)
        self.assertTrue(check(no_shutdown))

        valid = make_log(named_scenarios={"PaymentTests#fault": "executed"}, absent=(), include_shutdown=True)
        self.assertEqual([], check(valid))
        self.assertTrue(check(valid + "[Thread-1/ERROR] Error in watcher\n"))
        self.assertTrue(check(valid.replace("1.20.1-3.15.0", "1.20.1-3.16.4")))

    def test_upstream_missing_recipe_is_not_ans_failure(self):
        noise = [
            "Unknown item 'minecraft:wind_charge'",
            "[main/ERROR] [net.minecraft.world.item.crafting.RecipeManager/]: Parsing error loading recipe irons_spellbooks:expulsion_ring",
            "[Server thread/ERROR] [net.minecraft.Util/]: Invalid entity rotation: NaN, discarding.",
        ]
        log = make_log(pre_completion_lines=noise, include_shutdown=True)
        errs = verify(log, required=88, executed=53, skipped=10, present=["irons_spellbooks"], absent=["ars_zero"], require_shutdown=True)
        self.assertEqual([], errs)

    def test_d2_probe_only_five_sentinels_vs_full_totals_fails(self):
        sentinels = {
            "Suite#s1": "executed",
            "Suite#s2": "executed",
            "Suite#s3": "executed",
            "Suite#s4": "executed",
            "Suite#s5": "skipped",
        }
        for label, req, exe, skip, modver in [
            ("forge", 400, 279, 57, "1.20.1-3.15.0"),
            ("neoforge", 545, 412, 47, "1.21.1-3.16.3"),
        ]:
            only_five = [f"[INFO] ANS-SCENARIO id={k} verdict={v}" for k, v in sentinels.items()]
            log_missing = make_log(
                required=req, executed=exe, skipped=skip,
                present={"irons_spellbooks": modver}, absent=(),
                scenario_lines=only_five, include_shutdown=True,
            )
            errs = verify(log_missing, required=req, executed=exe, skipped=skip,
                          present=["irons_spellbooks"], versions={"irons_spellbooks": modver},
                          scenarios=sentinels, require_shutdown=True)
            self.assertTrue(any("unique executed" in e for e in errs), f"{label} missing executed not caught: {errs}")
            self.assertTrue(any("unique skipped" in e for e in errs), f"{label} missing skipped not caught: {errs}")

            combined = make_log(
                required=req, executed=exe, skipped=skip,
                present={"irons_spellbooks": modver}, absent=(),
                pre_completion_lines=["[Server thread/ERROR] [ars_n_spells]: FAILED to register packet handler"],
                scenario_lines=only_five, include_shutdown=True,
            )
            errs_combined = verify(combined, required=req, executed=exe, skipped=skip,
                                   present=["irons_spellbooks"], versions={"irons_spellbooks": modver},
                                   scenarios=sentinels, require_shutdown=True)
            self.assertGreaterEqual(len(errs_combined), 3, errs_combined)

    def test_d2_probe_ans_setup_error_alone_fails(self):
        for err_line in [
            "[Server thread/ERROR] [ars_n_spells]: FAILED to register packet handler",
            "[Server thread/ERROR] [com.otectus.arsnspells.ArsNSpells/]: Setup failure",
            "[Server thread/ERROR] [co.ot.ar.ArsNSpells/]: Abbreviated logger error",
            "[Server thread/FATAL] [ars_n_spells/]: Unrecoverable mismatch",
        ]:
            log = make_log(pre_completion_lines=[err_line], include_shutdown=True)
            self.assertTrue(
                any("Unexpected ANS error" in e for e in verify(
                    log, required=88, executed=53, skipped=10,
                    present=["irons_spellbooks"], absent=["ars_zero"], require_shutdown=True)),
                err_line,
            )
            self.assertTrue(
                any("Unexpected ANS error" in e for e in verify(
                    log, required=88, executed=53, skipped=10,
                    present=["irons_spellbooks"], absent=["ars_zero"], require_shutdown=False)),
                err_line,
            )

    def test_duplicate_and_contradictory_scenario_records_fail(self):
        dup = build_scenarios(52, 10) + [
            "[INFO] ANS-SCENARIO id=Suite#dup verdict=executed",
            "[INFO] ANS-SCENARIO id=Suite#dup verdict=executed",
        ]
        errs_dup = verify(make_log(scenario_lines=dup), required=88, executed=53, skipped=10,
                          present=["irons_spellbooks"], absent=["ars_zero"])
        self.assertTrue(any("Duplicate scenario record" in e for e in errs_dup), errs_dup)

        contra = build_scenarios(52, 9) + [
            "[INFO] ANS-SCENARIO id=Suite#flip verdict=executed",
            "[INFO] ANS-SCENARIO id=Suite#flip verdict=skipped",
        ]
        errs_contra = verify(make_log(scenario_lines=contra), required=88, executed=53, skipped=10,
                             present=["irons_spellbooks"], absent=["ars_zero"])
        self.assertTrue(any("Contradictory scenario verdicts" in e for e in errs_contra), errs_contra)

    def test_out_of_order_completion_and_shutdown_fail(self):
        summary_before_pass = "\n".join([
            "[INFO] ANS-PROFILE mod=irons_spellbooks expected=present version=1.20.1-3.15.0",
            "[INFO] ANS-GAMETEST executed=1 skipped=0 byMod={}",
            "[INFO] ANS-SCENARIO id=Suite#s0 verdict=executed",
            "[INFO] All 10 required tests passed :)",
            "[Server thread/INFO] Stopping server",
            "[Server thread/INFO] ANS-GAMETEST shutdown=complete",
        ]) + "\n"
        self.assertTrue(verify(summary_before_pass, required=10, executed=1, skipped=0,
                               present=["irons_spellbooks"], require_shutdown=True))

        shutdown_before_stop = "\n".join([
            "[INFO] All 10 required tests passed :)",
            "[INFO] ANS-SCENARIO id=Suite#s0 verdict=executed",
            "[INFO] ANS-GAMETEST executed=1 skipped=0 byMod={}",
            "[Server thread/INFO] ANS-GAMETEST shutdown=complete",
            "[Server thread/INFO] Stopping server",
        ]) + "\n"
        self.assertTrue(verify(shutdown_before_stop, required=10, executed=1, skipped=0, require_shutdown=True))

        stopping_before_summary = "\n".join([
            "[INFO] All 10 required tests passed :)",
            "[Server thread/INFO] Stopping server",
            "[INFO] ANS-SCENARIO id=Suite#s0 verdict=executed",
            "[INFO] ANS-GAMETEST executed=1 skipped=0 byMod={}",
            "[Server thread/INFO] ANS-GAMETEST shutdown=complete",
        ]) + "\n"
        self.assertTrue(verify(stopping_before_summary, required=10, executed=1, skipped=0, require_shutdown=True))

    def test_intentional_injected_event_faults_distinguished_from_unexpected_ones(self):
        allowed = make_log(
            pre_completion_lines=[
                "[Server thread/ERROR] [net.neoforged.bus.EventBus/EVENTBUS]: Exception caught during firing event: ANS GameTest injected second-glyph level failure",
                "[Server thread/ERROR] [net.minecraftforge.eventbus.EventBus/EVENTBUS]: Exception caught during firing event: Expected injected cost listener failure",
            ],
            include_shutdown=True,
        )
        self.assertEqual([], verify(allowed, required=88, executed=53, skipped=10,
                                    present=["irons_spellbooks"], absent=["ars_zero"], require_shutdown=True))

        unexpected = make_log(
            pre_completion_lines=[
                "[Server thread/ERROR] [net.neoforged.bus.EventBus/EVENTBUS]: Exception caught during firing event: java.lang.NullPointerException: real bug",
            ],
            include_shutdown=True,
        )
        errs = verify(unexpected, required=88, executed=53, skipped=10,
                      present=["irons_spellbooks"], absent=["ars_zero"], require_shutdown=True)
        self.assertTrue(any("Unexpected gameplay event error" in e for e in errs), errs)


if __name__ == "__main__":
    unittest.main()
