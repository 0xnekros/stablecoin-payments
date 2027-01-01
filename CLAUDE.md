# Rules for agents

- What's correct is in docs/ledger-rules.md. If a rule, a test and the code disagree, stop and report it with amounts. Don't pick one yourself.
- Change only what the task names. Tests, build files, docs/ and this file are off limits unless the task says so.
- Before you finish, run `./gradlew :ledger:test` and report the real result: what passed, what failed, what you didn't run. After two failed fixes, stop and report.
- ledger is plain Java, no Spring. Amounts go through Money, never raw long or BigDecimal. New types are package-private unless the task says public.
- No rule IDs (C5) or task names (T9) in code, comments or test names. Don't commit, push or read secrets.
