package com._0xnekros.payments.ledger;

/** ACTIVE counts against available until its transfer is posted. RELEASED never counts. */
enum HoldStatus { ACTIVE, RELEASED }
