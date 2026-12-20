package com.gigfinder.model.enums;

public enum WalletTransactionType {
    /** A client's payment for a completed job, credited to the worker. */
    JOB_EARNING,
    /** Money added to the wallet (only possible once a payment gateway confirms it). */
    TOP_UP,
    /** A payout request: the balance is held, then an admin transfers it or rejects it. */
    WITHDRAWAL,
    /** A rejected withdrawal's amount given back. */
    REFUND
}
