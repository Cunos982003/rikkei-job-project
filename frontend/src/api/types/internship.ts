export interface HiredCandidate {
    userId: string;
    candidateName: string;
    candidateEmail?: string;
    applicationId: string;
    hiredAt?: string;
}

export interface PlacedCandidate {
    placementId: string;
    applicationId: string;
    userId: string;
    candidateName: string;
    candidateEmail?: string;
    batchId: string;
    placedAt: string;
}

export interface InternshipDemand {
    jobId: string;
    title?: string;
    jobTitle?: string;
    companyId?: string;
    companyName: string;
    preferredBatch?: string | null;
    durationWeeks?: number | null;
    quantity?: number;
    deadline?: string;
    hiredPendingCount?: number;
    hiredCandidates: HiredCandidate[];
    placedCandidates?: PlacedCandidate[];
}

export interface CompanyIntern {
    placementId?: string;
    id?: string;
    userId?: string;
    jobId?: string;
    jobTitle?: string | null;
    jobPosition?: string | null;
    jobVisibility?: string | null;
    internName?: string;
    candidateName?: string;
    candidateEmail?: string;
    batchId?: string;
    batchName: string;
    mentorEmail?: string | null;
    acceptedTasksCount: number;
    finalScore?: number | null;
    currentScore?: number | null;
    status?: string;
    placedAt?: string;
}

export interface PlacementHistoryItem {
    id: string;
    jobId: string;
    jobTitle: string;
    companyName: string;
    userId: string;
    candidateName: string;
    candidateEmail?: string;
    applicationId: string;
    batchId: string;
    status: "PLACED" | "COMPLETED" | "CANCELLED" | string;
    source?: string | null;
    placedBy?: string;
    placedByName?: string;
    placedAt: string;
    cancelledBy?: string;
    cancelledByName?: string | null;
    cancelledAt?: string | null;
}
