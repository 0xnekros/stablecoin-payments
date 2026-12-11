# ADR 12: Which metric means "the money has diverged"? Which fields does an entry need?

Status:        proposed
Date:          2026-12-04

Context:
The ledger holds two kinds of money: merchants' money (my liability to them)
and my own money (fees). I must always be able to pay every merchant what
I owe. Stage 1 has no chain and no bank, so nothing outside the ledger
exists to compare against yet.
Entries are the only record of what happened, so whatever an entry doesn't
capture at write time is lost.

Options:
Divergence
a debits = credits across all entries
b funds held for merchants ≥ what I owe merchants (fees separated)
c reconciliation: ledger vs outside reality (chain, bank)

Mutability
a append-only: corrections are new entries
b rows updatable

Entry fields                                                      
required now:   transfer id, account, amount (minor units),
currency, posted_at
write-time only (can't backfill old rows): posted_at, external_ref
candidates:     effective_date, reverses_entry_id, pool

Decision:
Divergence: a and b. A failing check means something is wrong.
a catches bugs in my posting code
b catches merchants' money being spent as mine
c isn't possible in stage 1                                     
Mutability: append-only. Accounting rule "reversals, not edits"
(Project.md, stage 1). Reconsider after Khononov ch 6–7.
Entry fields: —

Consequences:

+ any balance can be recomputed from entries                      
  − a mistake can't be fixed in place: needs a reversing entry,
  so the reversal design comes earlier

Open:

- divergence c: reconciliation against the chain → stage 2
- entry fields: which candidates are needed in stage 1 → M1
- external_ref vs idempotency key: one field or two? → ADR 5
- how append-only is enforced in the database → D1

Confirmation:

- test: sum of entries = 0 after every test (M1 lab)
- test: merchant funds ≥ merchant liabilities after every test    