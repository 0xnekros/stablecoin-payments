package com._0xnekros.payments.ledger;

import java.util.List;

final class TransferSupport {

    private TransferSupport() {
    }

    /** Create a POSTED transfer from these entries, through the root's checks. */
    static Transfer posted(TransferId id, List<Entry> entries) {
        Transfer.Builder builder = Transfer.builder(id).type(TransferType.MERCHANT_TRANSFER);
        entries.forEach(builder::add);
        return builder.post();
    }

    static void attemptChangeAfterPosting(Transfer posted, Entry extra) {
        // have a builder and one factory. No draft
    }
}
