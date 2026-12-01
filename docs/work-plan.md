# PayLink — Phase 2 Work Plan · choose one of two options

Two candidate plans are written out in full. Decide as a team, then delete the loser
and rename the winner to `work-plan.md`.

| | [Option B — subsystem waves, rotating pairs](work-plan-option-B-subsystem-waves.md) | [Option C — parallel tracks, rebalanced hours](work-plan-option-C-parallel-tracks.md) |
| :--- | :--- | :--- |
| **Model** | Finish subsystems **one by one** in dependency order; 2 subsystems per wave, each built by a pair; pairs swap partners every wave | 4 parallel tracks, **fixed module owners**, interface-first; hours equalized by moving tasks |
| **Fairness** | By construction: everyone ~14 h/week *and* everyone drives every subsystem at least once | Hours equal (~14–16 h/week each), but learning stays lane-bound; mitigated by cross-review rule |
| **Speed / deadline risk** | ~15% slower than C; waves 5–6 depend on the Thu 11 checkpoint passing | Fastest on paper, but most fragile for a team still learning Spring (cross-track breakage) |
| **Coordination effort** | Low — one interface agreement per wave (~1 h) | High — interface-first discipline across 4 tracks from day 1 |
| **Single-point-of-failure risk** | Low — everything is built by a pair | High — e.g. only Rahma understands the ledger |
| **Best if** | You value equal learning + robustness more than raw speed | You're confident in the interface discipline and want max buffer before Dec 18 |

Both plans share: same week-0 learning ramp tasks, same TDD commit convention
(`test:` → `feat:` → `refactor:`), same drop order (NetCo → FR-27/28 → UI polish →
**never** state machine/idempotency/holds/hard cases/coverage/v2/ADRs), same grading checklist.

**Decision rule for the team meeting:** if more than one person says "I'd be lost if the
ledger/state-machine person disappeared" → pick B. If everyone is comfortable being the
sole owner of a lane → C is faster.
