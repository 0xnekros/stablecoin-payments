# ADR 2: Is the balance calculated from entries, or stored separately with a lock?

**Status:** proposed, 18 December 2026. Provisional shape for the in-memory ledger (stage 1, step 4).
Steps 5 (concurrency) and 7 (hot account) can overturn it with measurements.

## Context

- Every transfer writes entries, and entries are the source of truth.
- A payout must be refused if the merchant doesn't have the money, also when two payouts
  decide from the same old balance.
- Every deposit and payout of every merchant writes a `custody` entry. Nothing checks the
  `custody` balance before posting.
- A merchant's balance is checked before every payout, but only that merchant's own flows use it.
- One merchant may reach about 1M entries in a year.
- Outside facts (a reorg) and corrections can't be refused, even if a balance goes below 0.

There are two separate decisions here: where the balance lives, and when the money is secured.

## Options

**Storage**

1. Computed: sum the entries when the balance is needed.
2. Stored: a balance on the account row, updated with every transfer.

**Transaction**

1. One commit: check and post together.
2. Reserve first: reserve → post → release, each step its own commit.

## Decision

**Storage: computed from entries, for all accounts.**
With a stored balance, `custody` is one row that everyone waits for. In a Postgres 16 run, N's payout
waited 699 ms on the `custody` row while M's transaction was held open for 1 s. With a computed balance
it didn't wait, because each transfer only adds its own rows. A stored balance can also drift
from the entries. A computed one can't.

If summing gets too slow, I add a snapshot (balance up to entry n, plus the entries after it).
It can be deleted and rebuilt from the entries. Not built now.

**Transaction: reserve → post → release.**
Each step is a separate commit, so it still works if accounts and transfers end up in different
databases. One commit doesn't.

**How it works**

- `Account` has id, currency, status, type and version. It has no balance.
- available = balance − active holds. A hold counts only until its transfer is posted.
- Reserve: read, check available ≥ amount, then save against the account's version. If the version
  changed, reload and decide again.
- Every debit we decide on reserves first. Facts and corrections skip the check and post directly,
  but they still change the version.
- Company money (custody − what we owe merchants) has its own record with a version and no stored
  amount. Only postings that lower it touch that record.

## Consequences

**Easier**

- Payouts of different merchants don't wait for each other.
- No second copy of the balance to keep in sync.
- The steps survive a later split into several databases.

**Harder**

- Every check sums entries, so it gets slower as an account grows.
- More states: reserved, posted, released. A crash between steps leaves a stuck hold, so something
  must finish or release it (outbox, stage 3).
- A debit that checks the balance instead of available, or skips the reserve, breaks the rule.

**Strongest argument against:** no database split is planned, and a payout in stage 1 is an instant
ledger transfer. I carry the extra states before I need them. Adding holds later might be cheap
if every debit already goes through one guard.

## Open

- When is summing too slow, and is a snapshot needed? → step 7
- Does this hold under real parallel transfers in Postgres? → step 5
- How is a snapshot taken without missing an entry that commits late? A run showed it: entry 3
  committed after a snapshot up to entry 4, so the balance was 170.00 instead of 130.00
  → only if step 7 needs a snapshot
- Where does the hold live: inside `Account`, or as its own record? → DM2-lab, task 8
- After a reorg, does the merchant go below 0, or does the debt move to an "owes us" account?
  If it goes below 0, company money must count that balance as 0 → ADR 6, stage 2

## Confirmation

- Two payouts of 40.00 from 50.00, both decided from the same old balance: exactly one passes
- Stopped after reserve: balance 50.00, available 10.00, nothing lost
- Stopped after post: available is still right, the hold isn't subtracted twice
- A reversal that loses a race is retried and posted, even below 0
- Two postings that together spend more company money than we have: exactly one passes
- Step 5: the same tests pass in Postgres with parallel transfers
- Step 7: measured against the stored balance, at 1, 8 and 64 parallel transfers