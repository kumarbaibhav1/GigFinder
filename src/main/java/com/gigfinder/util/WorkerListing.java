package com.gigfinder.util;

import com.gigfinder.model.WorkerProfile;
import com.gigfinder.model.enums.VerificationStatus;

/** Which workers the public sees, gets job alerts for, and ranks: verified and not banned. */
public final class WorkerListing {

    private WorkerListing() {
    }

    public static boolean isListed(WorkerProfile worker) {
        return worker.getVerificationStatus() == VerificationStatus.VERIFIED
                && worker.getUser() != null
                && !Boolean.TRUE.equals(worker.getUser().getBanned());
    }
}
