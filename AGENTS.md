# Routine clock engineering rules

Read Routine-clock.md before changing behaviour. Keep shared scheduling decisions in the canonical Dafny source in mattyv/nas-search-mcp. Follow that repository's own instructions when working there.

## Test first

- For each behaviour change or bug fix, write a failing example first. Run it and check that it fails for the intended reason. Make the smallest change that passes, then refactor and rerun. Record the commands and red/green evidence. A missing dependency or disconnected tablet is a blocked check, never a red test.
- For a pure invariant, a failing Dafny proof obligation followed by successful verification can supply that evidence. Specify the property before implementing the rule. Check preconditions admit the intended inputs. Never weaken the contract, assume the result or disable verification to get green.
- Map acceptance criteria to proofs, executable tests or both. A proved invariant needs no duplicate unit test solely for coverage. Keep examples that check user intent and exercise actual generated Go and Java code through their adapters with the same fixtures.

## Boundaries and integration

- Use the real implementation where practical. Inject time and external ports. When unavailable, use deterministic stubs for external responses, a controllable clock and stateful fakes for disconnected peers. Do not stub the rule under test or implement a second scheduler in a fake.
- Exercise the same contract against doubles and real adapters when available. Use temporary real SQLite databases for transactions and migrations. Test serialisation, stale revisions, duplicate commands, reconnects, time zones, permission failures and UI behaviour outside the proof boundary.
- Report proofs, stubbed tests, real integrations and device checks separately. Record blocked cases, reason and exact follow-up. Never count a stubbed pass as a live integration pass.
