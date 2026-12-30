
import {
    useCallback,
    useEffect,
    useMemo,
    useRef,
    useState,
} from "react";

import {
    Award,
    Search,
    RefreshCw,
    UserRound,
    ShieldCheck,
    Clock,
    Ban,
    CheckCircle2,
    AlertCircle,
    SlidersHorizontal,
    Undo2,
    ChevronLeft,
    ChevronRight,
    Users,
    ArrowUpDown,
    Filter,
    X,
} from "lucide-react";

import { toast } from "sonner";

import { Button } from "../../components/common/Button";
import { Input } from "../../components/common/Input";
import { Modal } from "../../components/common/Modal";

import {
    adminBadgeApi,
    type BadgeCandidate,
    type BadgeHistory,
    type BadgeRule,
    type ScoreAdjustmentItem,
} from "../../api/endpoints/admin-badge.api";
import {
    profileApi,
    type CompetencyProfileData,
    type SkillCompetencyItem,
} from "../../api/endpoints/profile.api";
import { shouldToastInCatch } from "@/utils/jobSafety";

function getApiErrorMessage(error: unknown, fallback: string): string {
    if (error && typeof error === "object" && "response" in error) {
        const response = (
            error as { response?: { data?: { message?: string } } }
        ).response;
        if (response?.data?.message) {
            return response.data.message;
        }
    }
    return error instanceof Error && error.message ? error.message : fallback;
}

async function fetchBadgeRules(): Promise<BadgeRule[]> {
    const response = await adminBadgeApi.getRules();
    if (!response.success) {
        throw new Error(
            response.message || "Không thể tải quy tắc huy hiệu."
        );
    }
    return response.data ?? [];
}

async function fetchBadgeCandidates(keyword: string): Promise<BadgeCandidate[]> {
    const response = await adminBadgeApi.searchCandidates(keyword.trim());
    if (!response.success) {
        throw new Error(response.message || "Không thể tìm kiếm ứng viên.");
    }
    return response.data ?? [];
}

type CandidateSortOption = "DEFAULT" | "NAME_ASC" | "NAME_DESC" | "EMAIL_ASC" | "CLASS_ASC";
type BadgeStatusFilter = "ALL" | "ACTIVE" | "REVOKED";
type BadgeTypeFilter = "ALL" | "MANUAL" | "AUTO";
type BadgeSortOption = "GRANTED_DESC" | "GRANTED_ASC" | "NAME_ASC" | "NAME_DESC" | "STATUS_ACTIVE_FIRST";

export function AdminBadgesPage() {
    // =====================================
    // STATE
    // =====================================

    const [candidates, setCandidates] = useState<BadgeCandidate[]>([]);
    const [rules, setRules] = useState<BadgeRule[]>([]);
    const [history, setHistory] = useState<BadgeHistory[]>([]);

    const [keyword, setKeyword] = useState("");
    const [classFilter, setClassFilter] = useState("ALL");
    const [candidateSort, setCandidateSort] = useState<CandidateSortOption>("DEFAULT");
    const [hideLoadTest, setHideLoadTest] = useState(true);
    const [page, setPage] = useState(1);
    const [pageSize, setPageSize] = useState(10);
    const [checkedUserIds, setCheckedUserIds] = useState<string[]>([]);

    const [badgeKeyword, setBadgeKeyword] = useState("");
    const [badgeStatusFilter, setBadgeStatusFilter] = useState<BadgeStatusFilter>("ALL");
    const [badgeTypeFilter, setBadgeTypeFilter] = useState<BadgeTypeFilter>("ALL");
    const [badgeSort, setBadgeSort] = useState<BadgeSortOption>("GRANTED_DESC");

    const [selectedCandidate, setSelectedCandidate] =
        useState<BadgeCandidate | null>(null);

    const [loading, setLoading] = useState(true);
    const [rulesLoading, setRulesLoading] = useState(true);
    const [historyLoading, setHistoryLoading] = useState(false);
    const [submitting, setSubmitting] = useState(false);

    const [pageError, setPageError] = useState("");

    const [grantModalOpen, setGrantModalOpen] = useState(false);
    const [grantMode, setGrantMode] = useState<"single" | "batch">("single");

    const [revokeTarget, setRevokeTarget] =
        useState<BadgeHistory | null>(null);

    const [selectedRuleId, setSelectedRuleId] = useState("");
    const [grantReason, setGrantReason] = useState("");
    const [revokeReason, setRevokeReason] = useState("");
    const [grantErrors, setGrantErrors] = useState<{ ruleId?: string; reason?: string }>({});
    const [revokeError, setRevokeError] = useState("");

    const [competency, setCompetency] = useState<CompetencyProfileData | null>(null);
    const [adjustments, setAdjustments] = useState<ScoreAdjustmentItem[]>([]);
    const [competencyLoading, setCompetencyLoading] = useState(false);

    const [adjustTarget, setAdjustTarget] = useState<SkillCompetencyItem | null>(null);
    const [adjustScoreValue, setAdjustScoreValue] = useState("");
    const [adjustReason, setAdjustReason] = useState("");
    const [adjustError, setAdjustError] = useState("");

    const [removeTarget, setRemoveTarget] = useState<SkillCompetencyItem | null>(null);
    const [removeReason, setRemoveReason] = useState("");
    const [removeError, setRemoveError] = useState("");

    // Tránh kết quả request cũ ghi đè request mới.
    const searchRequestId = useRef(0);
    const historyRequestId = useRef(0);

    // =====================================
    // COMPUTED DATA
    // =====================================

    const displayedHistory = useMemo(
        () => (selectedCandidate ? history : []),
        [selectedCandidate, history]
    );

    const activeBadges = useMemo(
        () => displayedHistory.filter((item) => item.active),
        [displayedHistory]
    );

    const inactiveBadges = useMemo(
        () => displayedHistory.filter((item) => !item.active),
        [displayedHistory]
    );

    const compareBadges = useCallback(
        (a: BadgeHistory, b: BadgeHistory): number => {
            const labelA = `${a.badgeCode ?? ""} ${a.skillName ?? ""}`.trim();
            const labelB = `${b.badgeCode ?? ""} ${b.skillName ?? ""}`.trim();
            const timeA = new Date(a.grantedAt).getTime() || 0;
            const timeB = new Date(b.grantedAt).getTime() || 0;
            switch (badgeSort) {
                case "GRANTED_ASC":
                    return timeA - timeB;
                case "NAME_ASC":
                    return labelA.localeCompare(labelB, "vi");
                case "NAME_DESC":
                    return labelB.localeCompare(labelA, "vi");
                case "STATUS_ACTIVE_FIRST":
                    if (a.active !== b.active) return a.active ? -1 : 1;
                    return timeB - timeA;
                case "GRANTED_DESC":
                default:
                    return timeB - timeA;
            }
        },
        [badgeSort]
    );

    const filteredBadges = useMemo(() => {
        const kw = badgeKeyword.trim().toLowerCase();
        const filtered = displayedHistory.filter((item) => {
            if (badgeStatusFilter === "ACTIVE" && !item.active) return false;
            if (badgeStatusFilter === "REVOKED" && item.active) return false;
            const isManual = item.grantedType === "MANUAL";
            if (badgeTypeFilter === "MANUAL" && !isManual) return false;
            if (badgeTypeFilter === "AUTO" && isManual) return false;
            if (kw) {
                const hay = [
                    item.badgeCode,
                    item.skillName ?? "",
                    item.grantReason ?? "",
                    item.revokeReason ?? "",
                ]
                    .join(" ")
                    .toLowerCase();
                if (!hay.includes(kw)) return false;
            }
            return true;
        });
        return [...filtered].sort(compareBadges);
    }, [displayedHistory, badgeKeyword, badgeStatusFilter, badgeTypeFilter, compareBadges]);

    const filteredActiveBadges = useMemo(
        () => filteredBadges.filter((item) => item.active),
        [filteredBadges]
    );

    const hasActiveBadgeFilters =
        badgeKeyword.trim() !== "" ||
        badgeStatusFilter !== "ALL" ||
        badgeTypeFilter !== "ALL" ||
        badgeSort !== "GRANTED_DESC";

    const selectedRule = useMemo(
        () => rules.find(
            (rule) => String(rule.id) === selectedRuleId
        ),
        [rules, selectedRuleId]
    );

    // Không cho trao lại huy hiệu đang có hiệu lực (chỉ áp dụng khi trao đơn lẻ).
    const availableRules = useMemo(
        () =>
            grantMode === "batch"
                ? rules
                : rules.filter(
                      (rule) =>
                          !activeBadges.some(
                              (badge) =>
                                  String(badge.badgeRuleId) === String(rule.id)
                          )
                  ),
        [rules, activeBadges, grantMode]
    );

    const classOptions = useMemo(() => {
        const classes = new Set<string>();
        let hasEmpty = false;
        for (const c of candidates) {
            if (hideLoadTest && c.email?.toLowerCase().endsWith("@rikkeijobs.loadtest")) {
                continue;
            }
            const code = c.classCode?.trim();
            if (code) {
                classes.add(code);
            } else {
                hasEmpty = true;
            }
        }
        const sorted = Array.from(classes).sort((a, b) => a.localeCompare(b));
        return { sorted, hasEmpty };
    }, [candidates, hideLoadTest]);

    const filteredCandidates = useMemo(() => {
        const kw = keyword.trim().toLowerCase();
        const filtered = candidates.filter((c) => {
            if (hideLoadTest && c.email?.toLowerCase().endsWith("@rikkeijobs.loadtest")) {
                return false;
            }
            if (classFilter === "NONE") {
                if (c.classCode?.trim()) return false;
            } else if (classFilter !== "ALL") {
                if ((c.classCode?.trim() ?? "") !== classFilter) return false;
            }
            if (kw) {
                const name = (c.fullName ?? "").toLowerCase();
                const email = (c.email ?? "").toLowerCase();
                const cls = (c.classCode ?? "").toLowerCase();
                if (!name.includes(kw) && !email.includes(kw) && !cls.includes(kw)) {
                    return false;
                }
            }
            return true;
        });
        if (candidateSort === "DEFAULT") {
            return filtered;
        }
        return [...filtered].sort((a, b) => {
            const nameA = (a.fullName ?? "").trim();
            const nameB = (b.fullName ?? "").trim();
            const emailA = (a.email ?? "").trim();
            const emailB = (b.email ?? "").trim();
            const clsA = (a.classCode ?? "").trim();
            const clsB = (b.classCode ?? "").trim();
            switch (candidateSort) {
                case "NAME_ASC":
                    return nameA.localeCompare(nameB, "vi") || emailA.localeCompare(emailB, "vi");
                case "NAME_DESC":
                    return nameB.localeCompare(nameA, "vi") || emailA.localeCompare(emailB, "vi");
                case "EMAIL_ASC":
                    return emailA.localeCompare(emailB, "vi");
                case "CLASS_ASC":
                    return clsA.localeCompare(clsB, "vi") || nameA.localeCompare(nameB, "vi");
                default:
                    return 0;
            }
        });
    }, [candidates, hideLoadTest, classFilter, keyword, candidateSort]);

    const totalPages = useMemo(
        () => Math.max(1, Math.ceil(filteredCandidates.length / pageSize)),
        [filteredCandidates.length, pageSize]
    );

    const safePage = Math.min(page, totalPages);

    const paginatedCandidates = useMemo(() => {
        const start = (safePage - 1) * pageSize;
        return filteredCandidates.slice(start, start + pageSize);
    }, [filteredCandidates, safePage, pageSize]);

    const checkedIdSet = useMemo(() => new Set(checkedUserIds), [checkedUserIds]);

    const allPageChecked = useMemo(
        () =>
            paginatedCandidates.length > 0 &&
            paginatedCandidates.every((c) => checkedIdSet.has(c.userId)),
        [paginatedCandidates, checkedIdSet]
    );

    // =====================================
    // LOAD BADGE RULES
    // =====================================

    const applyCandidateResults = useCallback((result: BadgeCandidate[]) => {
        setCandidates(result);
        setPage(1);
        setCheckedUserIds((prev) => {
            if (prev.length === 0) return prev;
            const validIds = new Set(result.map((c) => c.userId));
            return prev.filter((id) => validIds.has(id));
        });
        setSelectedCandidate((current) => {
            if (!current) return null;
            return result.find((item) => item.userId === current.userId) ?? null;
        });
        if (result.length === 0) {
            historyRequestId.current++;
            setHistory([]);
            setCompetency(null);
            setAdjustments([]);
        }
    }, []);

    const resetCandidateSelectionOnError = useCallback((error: unknown) => {
        console.error("Search candidates error:", error);
        setCandidates([]);
        setSelectedCandidate(null);
        setHistory([]);
        setCompetency(null);
        setAdjustments([]);
        const message = getApiErrorMessage(
            error,
            "Không thể tải danh sách ứng viên."
        );
        setPageError(message);
        toast.error(message);
    }, []);

    const loadRules = useCallback(async () => {
        setRulesLoading(true);

        try {
            const data = await fetchBadgeRules();
            setRules(data);
            return true;
        } catch (error) {
            console.error("Load badge rules error:", error);
            if (shouldToastInCatch(error)) {
              toast.error(
                getApiErrorMessage(
                    error,
                    "Không thể tải danh sách quy tắc huy hiệu."
                )
            );
            }
            return false;
        } finally {
            setRulesLoading(false);
        }
    }, []);

    // =====================================
    // SEARCH CANDIDATES
    // =====================================

    const searchCandidates = useCallback(
        async (value: string) => {
            const requestId = ++searchRequestId.current;
            setLoading(true);
            setPageError("");

            try {
                const data = await fetchBadgeCandidates(value);
                if (requestId !== searchRequestId.current) return false;
                applyCandidateResults(data);
                return true;
            } catch (error) {
                if (requestId !== searchRequestId.current) return false;
                resetCandidateSelectionOnError(error);
                return false;
            } finally {
                if (requestId === searchRequestId.current) {
                    setLoading(false);
                }
            }
        },
        [applyCandidateResults, resetCandidateSelectionOnError]
    );

    // =====================================
    // LOAD CANDIDATE HISTORY
    // =====================================

    const loadHistory = useCallback(async (userId: string) => {
        const requestId = ++historyRequestId.current;

        setHistoryLoading(true);
        setCompetencyLoading(true);
        setHistory([]);
        setCompetency(null);
        setAdjustments([]);

        try {
            const [historyRes, competencyRes, adjustmentsRes] = await Promise.all([
                adminBadgeApi.getHistory(userId),
                profileApi.getUserCompetency(userId).catch(() => null),
                adminBadgeApi.getSkillAdjustments(userId).catch(() => null),
            ]);

            if (requestId !== historyRequestId.current) return;

            if (!historyRes.success) {
                throw new Error(
                    historyRes.message || "Không thể tải lịch sử huy hiệu."
                );
            }

            setHistory(historyRes.data ?? []);
            setCompetency(competencyRes?.success ? (competencyRes.data ?? null) : null);
            setAdjustments(adjustmentsRes?.success ? (adjustmentsRes.data ?? []) : []);
        } catch (error) {
            if (requestId !== historyRequestId.current) return;

            console.error("Load badge history error:", error);

            setHistory([]);
            setCompetency(null);
            setAdjustments([]);

            if (shouldToastInCatch(error)) {
              toast.error(
                getApiErrorMessage(error, "Không thể tải lịch sử huy hiệu.")
            );
            }
        } finally {
            if (requestId === historyRequestId.current) {
                setHistoryLoading(false);
                setCompetencyLoading(false);
            }
        }
    }, []);

    // =====================================
    // INITIAL LOAD
    // =====================================

    useEffect(() => {
        let active = true;
        const candidateRequestId = ++searchRequestId.current;

        fetchBadgeRules()
            .then((data) => {
                if (active) setRules(data);
            })
            .catch((error) => {
                if (!active) return;
                console.error("Load badge rules error:", error);
                if (shouldToastInCatch(error)) {
                  toast.error(
                    getApiErrorMessage(
                        error,
                        "Không thể tải danh sách quy tắc huy hiệu."
                    )
                );
                }
            })
            .finally(() => {
                if (active) setRulesLoading(false);
            });

        fetchBadgeCandidates("")
            .then((data) => {
                if (!active || candidateRequestId !== searchRequestId.current) {
                    return;
                }
                applyCandidateResults(data);
            })
            .catch((error) => {
                if (!active || candidateRequestId !== searchRequestId.current) {
                    return;
                }
                resetCandidateSelectionOnError(error);
            })
            .finally(() => {
                if (active && candidateRequestId === searchRequestId.current) {
                    setLoading(false);
                }
            });

        return () => {
            active = false;
        };
    }, [applyCandidateResults, resetCandidateSelectionOnError]);

    // =====================================
    // SELECT CANDIDATE
    // =====================================

    const handleClearSelectedCandidate = useCallback(() => {
        historyRequestId.current++;
        setSelectedCandidate(null);
        setHistory([]);
        setCompetency(null);
        setAdjustments([]);
        setHistoryLoading(false);
        setCompetencyLoading(false);
        setRevokeTarget(null);
        setAdjustTarget(null);
        setRemoveTarget(null);
        if (grantMode === "single") {
            setGrantModalOpen(false);
        }
    }, [grantMode]);

    const handleSelectCandidate = (candidate: BadgeCandidate) => {
        if (selectedCandidate?.userId === candidate.userId) {
            handleClearSelectedCandidate();
            return;
        }

        setSelectedCandidate(candidate);
        void loadHistory(candidate.userId);
    };

    // =====================================
    // REFRESH
    // =====================================

    const handleRefresh = async () => {
        const [candidatesOk, rulesOk] = await Promise.all([
            searchCandidates(keyword),
            loadRules(),
            selectedCandidate
                ? loadHistory(selectedCandidate.userId)
                : Promise.resolve(),
        ]);

        if (candidatesOk && rulesOk) {
            toast.success("Đã làm mới dữ liệu huy hiệu.");
        }
    };

    const toggleCheckCandidate = (userId: string) => {
        setCheckedUserIds((prev) =>
            prev.includes(userId)
                ? prev.filter((id) => id !== userId)
                : [...prev, userId]
        );
    };

    const toggleCheckCurrentPage = () => {
        const pageIds = paginatedCandidates.map((c) => c.userId);
        if (pageIds.length === 0) return;
        setCheckedUserIds((prev) => {
            const next = new Set(prev);
            if (allPageChecked) {
                for (const id of pageIds) next.delete(id);
            } else {
                for (const id of pageIds) next.add(id);
            }
            return Array.from(next);
        });
    };

    const openBatchGrantModal = () => {
        if (checkedUserIds.length === 0) {
            toast.error("Vui lòng chọn ít nhất 1 ứng viên.");
            return;
        }
        setGrantMode("batch");
        setSelectedRuleId("");
        setGrantReason("");
        setGrantErrors({});
        setGrantModalOpen(true);
    };

    // =====================================
    // GRANT BADGE
    // =====================================

    const handleGrant = async () => {
        const targetIds =
            grantMode === "batch"
                ? checkedUserIds
                : selectedCandidate
                  ? [selectedCandidate.userId]
                  : [];

        if (targetIds.length === 0) {
            toast.error("Vui lòng chọn ứng viên.");
            return;
        }

        const nextErrors: { ruleId?: string; reason?: string } = {};
        if (!selectedRuleId) {
            nextErrors.ruleId = "Vui lòng chọn huy hiệu.";
        }

        if (grantReason.trim().length < 5) {
            nextErrors.reason = "Lý do trao huy hiệu phải có ít nhất 5 ký tự.";
        }

        if (grantMode === "single") {
            const alreadyHasBadge = activeBadges.some(
                (badge) =>
                    String(badge.badgeRuleId) === String(selectedRuleId)
            );
            if (alreadyHasBadge) {
                nextErrors.ruleId = "Ứng viên đã sở hữu huy hiệu này.";
            }
        }

        if (nextErrors.ruleId || nextErrors.reason) {
            setGrantErrors(nextErrors);
            return;
        }

        setGrantErrors({});
        setSubmitting(true);

        try {
            if (grantMode === "single" && selectedCandidate) {
                const response = await adminBadgeApi.grantBadge({
                    userId: selectedCandidate.userId,
                    badgeRuleId: selectedRuleId,
                    reason: grantReason.trim(),
                });

                if (!response.success) {
                    throw new Error(
                        response.message || "Không thể trao huy hiệu."
                    );
                }

                toast.success("Đã trao huy hiệu thành công.");
                setGrantModalOpen(false);
                setSelectedRuleId("");
                setGrantReason("");
                await loadHistory(selectedCandidate.userId);
            } else {
                const reason = grantReason.trim();
                const chunkSize = 5;
                let successCount = 0;
                let failedCount = 0;

                for (let i = 0; i < targetIds.length; i += chunkSize) {
                    const chunk = targetIds.slice(i, i + chunkSize);
                    const results = await Promise.allSettled(
                        chunk.map((userId) =>
                            adminBadgeApi.grantBadge({
                                userId,
                                badgeRuleId: selectedRuleId,
                                reason,
                            })
                        )
                    );
                    for (const r of results) {
                        if (r.status === "fulfilled" && r.value.success) {
                            successCount++;
                        } else {
                            failedCount++;
                        }
                    }
                }

                if (successCount > 0) {
                    toast.success(
                        failedCount > 0
                            ? `Đã trao huy hiệu cho ${successCount}/${targetIds.length} ứng viên (${failedCount} ứng viên đã có hoặc lỗi).`
                            : `Đã trao huy hiệu thành công cho ${successCount} ứng viên.`
                    );
                } else {
                    toast.error(
                        "Không thể trao huy hiệu (có thể các ứng viên đã sở hữu huy hiệu này)."
                    );
                }

                setGrantModalOpen(false);
                setSelectedRuleId("");
                setGrantReason("");
                setCheckedUserIds([]);

                if (
                    selectedCandidate &&
                    targetIds.includes(selectedCandidate.userId)
                ) {
                    await loadHistory(selectedCandidate.userId);
                }
            }
        } catch (error) {
            console.error("Grant badge error:", error);

            if (shouldToastInCatch(error)) {
              toast.error(
                getApiErrorMessage(error, "Không thể trao huy hiệu.")
            );
            }
        } finally {
            setSubmitting(false);
        }
    };

    // =====================================
    // REVOKE BADGE
    // =====================================

    const handleRevoke = async () => {
        if (!revokeTarget || !selectedCandidate) {
            return;
        }

        if (revokeReason.trim().length < 5) {
            setRevokeError("Lý do thu hồi phải có ít nhất 5 ký tự.");
            return;
        }

        setRevokeError("");
        setSubmitting(true);

        try {
            const response = await adminBadgeApi.revokeBadge(
                revokeTarget.id,
                revokeReason.trim()
            );

            if (!response.success) {
                throw new Error(
                    response.message || "Không thể thu hồi huy hiệu."
                );
            }

            toast.success("Đã thu hồi huy hiệu thành công.");

            setRevokeTarget(null);
            setRevokeReason("");

            await loadHistory(selectedCandidate.userId);
        } catch (error) {
            console.error("Revoke badge error:", error);

            if (shouldToastInCatch(error)) {
              toast.error(
                getApiErrorMessage(error, "Không thể thu hồi huy hiệu.")
            );
            }
        } finally {
            setSubmitting(false);
        }
    };

    // =====================================
    // ADJUST / REMOVE SKILL SCORE (DG-03)
    // =====================================

    const handleAdjustSkillScore = async () => {
        if (!adjustTarget || !selectedCandidate) {
            return;
        }
        const parsedScore = Number(adjustScoreValue);
        if (adjustScoreValue.trim() === "" || Number.isNaN(parsedScore) || parsedScore < 0 || parsedScore > 100 || !Number.isInteger(parsedScore)) {
            setAdjustError("Điểm kỹ năng phải là số nguyên từ 0 đến 100.");
            return;
        }
        if (!adjustReason.trim()) {
            setAdjustError("Lý do điều chỉnh điểm là bắt buộc.");
            return;
        }

        setAdjustError("");
        setSubmitting(true);
        try {
            const res = await adminBadgeApi.adjustSkillScore(
                selectedCandidate.userId,
                adjustTarget.skillId,
                { score: parsedScore, reason: adjustReason.trim() }
            );
            if (!res.success) {
                throw new Error(res.message || "Không thể điều chỉnh điểm kỹ năng.");
            }
            toast.success("Đã cập nhật điểm chỉnh tay và xét lại huy hiệu.");
            setAdjustTarget(null);
            setAdjustScoreValue("");
            setAdjustReason("");
            await loadHistory(selectedCandidate.userId);
        } catch (error) {
            if (shouldToastInCatch(error)) {
              toast.error(getApiErrorMessage(error, "Không thể điều chỉnh điểm kỹ năng."));
            }
        } finally {
            setSubmitting(false);
        }
    };

    const handleRemoveAdjustment = async () => {
        if (!removeTarget || !selectedCandidate) {
            return;
        }
        if (!removeReason.trim()) {
            setRemoveError("Vui lòng nhập lý do gỡ điểm chỉnh tay.");
            return;
        }

        setRemoveError("");
        setSubmitting(true);
        try {
            const res = await adminBadgeApi.removeSkillScoreAdjustment(
                selectedCandidate.userId,
                removeTarget.skillId,
                removeReason.trim()
            );
            if (!res.success) {
                throw new Error(res.message || "Không thể gỡ bỏ điểm chỉnh tay.");
            }
            toast.success("Đã gỡ bỏ điểm chỉnh tay và tính lại từ bằng chứng.");
            setRemoveTarget(null);
            setRemoveReason("");
            await loadHistory(selectedCandidate.userId);
        } catch (error) {
            if (shouldToastInCatch(error)) {
              toast.error(getApiErrorMessage(error, "Không thể gỡ bỏ điểm chỉnh tay."));
            }
        } finally {
            setSubmitting(false);
        }
    };

    // =====================================
    // HELPERS
    // =====================================

    const formatDate = (
        value: string | null | undefined
    ) => {
        if (!value) return "—";

        const date = new Date(value);

        if (Number.isNaN(date.getTime())) {
            return "—";
        }

        return date.toLocaleString("vi-VN");
    };

    const getBadgeTitle = (item: BadgeHistory) => {
        return item.skillName
            ? `${item.badgeCode} – ${item.skillName}`
            : item.badgeCode;
    };

    // =====================================
    // RENDER
    // =====================================

    return (
        <div className="space-y-6">

            {/* HEADER - RED BACKGROUND, WHITE TEXT */}
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-red-600 p-5 shadow-md">
                <div className="flex items-center gap-3">
                    <div className="flex h-12 w-12 items-center justify-center rounded-lg bg-white/15">
                        <Award className="h-7 w-7 text-white" />
                    </div>

                    <div>
                        <h1 className="text-2xl font-bold text-white">
                            Quản lý huy hiệu ứng viên
                        </h1>

                        <p className="mt-1 text-xs text-white/90">
                            ADMIN • Trao, thu hồi và theo dõi lịch sử huy hiệu Candidate
                        </p>
                    </div>
                </div>

                <Button
                    variant="outline"
                    leftIcon={<RefreshCw className="h-4 w-4" />}
                    onClick={() => void handleRefresh()}
                    disabled={loading || rulesLoading || submitting}
                    className="border-white bg-white text-red-600 hover:border-red-100 hover:bg-red-50 hover:text-red-700"
                >
                    Làm mới
                </Button>
            </div>

            {/* SUMMARY */}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">

                <div className="rounded-xl border border-border bg-surface p-4">
                    <div className="flex items-center gap-3">
                        <UserRound className="h-5 w-5 text-primary" />

                        <div>
                            <p className="text-xs text-muted">
                                Ứng viên tìm thấy
                            </p>

                            <p className="text-xl font-bold">
                                {loading ? "..." : filteredCandidates.length}
                            </p>
                        </div>
                    </div>
                </div>

                <div className="rounded-xl border border-border bg-surface p-4">
                    <div className="flex items-center gap-3">
                        <Award className="h-5 w-5 text-warning" />

                        <div>
                            <p className="text-xs text-muted">
                                Huy hiệu đang sở hữu
                            </p>

                            <p className="text-xl font-bold">
                                {historyLoading ? "..." : activeBadges.length}
                            </p>
                        </div>
                    </div>
                </div>

                <div className="rounded-xl border border-border bg-surface p-4">
                    <div className="flex items-center gap-3">
                        <ShieldCheck className="h-5 w-5 text-success" />

                        <div>
                            <p className="text-xs text-muted">
                                Tổng quy tắc huy hiệu
                            </p>

                            <p className="text-xl font-bold">
                                {rulesLoading ? "..." : rules.length}
                            </p>
                        </div>
                    </div>
                </div>
            </div>

            {/* SEARCH CANDIDATE */}
            <section className="rounded-xl border border-border bg-surface p-5">
                <div className="mb-4">
                    <h2 className="font-semibold">
                        Tìm kiếm ứng viên
                    </h2>

                    <p className="mt-1 text-xs text-muted">
                        Tìm theo họ tên hoặc email trong danh sách ứng viên.
                    </p>
                </div>

                <form
                    className="flex flex-col gap-3 lg:flex-row lg:items-center"
                    onSubmit={(event) => {
                        event.preventDefault();
                        setPage(1);
                        void searchCandidates(keyword);
                    }}
                >
                    <div className="flex-1">
                        <Input
                            value={keyword}
                            onChange={(event) => {
                                setKeyword(event.target.value);
                                setPage(1);
                            }}
                            placeholder="Nhập tên, email hoặc mã lớp..."
                            leftIcon={<Search className="h-4 w-4" />}
                        />
                    </div>

                    <select
                        value={classFilter}
                        onChange={(event) => {
                            setClassFilter(event.target.value);
                            setCheckedUserIds([]);
                            setPage(1);
                        }}
                        aria-label="Lọc theo lớp"
                        className="h-10 rounded-lg border border-border bg-surface px-3 text-sm"
                    >
                        <option value="ALL">Tất cả lớp</option>
                        {classOptions.sorted.map((cls) => (
                            <option key={cls} value={cls}>
                                {cls}
                            </option>
                        ))}
                        {classOptions.hasEmpty && (
                            <option value="NONE">Chưa có lớp</option>
                        )}
                    </select>

                    <select
                        value={candidateSort}
                        onChange={(event) => {
                            setCandidateSort(event.target.value as CandidateSortOption);
                            setPage(1);
                        }}
                        aria-label="Sắp xếp ứng viên"
                        className="h-10 rounded-lg border border-border bg-surface px-3 text-sm"
                    >
                        <option value="DEFAULT">Sắp xếp: Mặc định</option>
                        <option value="NAME_ASC">Tên ứng viên (A → Z)</option>
                        <option value="NAME_DESC">Tên ứng viên (Z → A)</option>
                        <option value="EMAIL_ASC">Email (A → Z)</option>
                        <option value="CLASS_ASC">Mã lớp (A → Z)</option>
                    </select>

                    {(keyword.trim() !== "" || classFilter !== "ALL" || candidateSort !== "DEFAULT") && (
                        <Button
                            type="button"
                            size="sm"
                            variant="outline"
                            onClick={() => {
                                setKeyword("");
                                setClassFilter("ALL");
                                setCandidateSort("DEFAULT");
                                setPage(1);
                            }}
                        >
                            Xóa lọc
                        </Button>
                    )}

                    <label className="flex cursor-pointer items-center gap-2 rounded-lg border border-border px-3 py-2 text-xs font-medium select-none">
                        <input
                            type="checkbox"
                            checked={hideLoadTest}
                            onChange={(event) => {
                                const nextHide = event.target.checked;
                                setHideLoadTest(nextHide);
                                if (nextHide) {
                                    setClassFilter("ALL");
                                }
                                setCheckedUserIds([]);
                                setPage(1);
                            }}
                            className="h-4 w-4 rounded border-border accent-primary"
                        />
                        <span>Ẩn dữ liệu load-test</span>
                    </label>

                    <Button
                        type="submit"
                        isLoading={loading}
                    >
                        Tìm kiếm
                    </Button>
                </form>

                {checkedUserIds.length > 0 && (
                    <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-lg border border-primary/30 bg-primary-light px-4 py-2.5 text-sm">
                        <div className="flex items-center gap-2 font-medium">
                            <Users className="h-4 w-4 text-primary" />
                            <span>Đã chọn {checkedUserIds.length} ứng viên</span>
                        </div>
                        <div className="flex items-center gap-2">
                            <Button
                                size="sm"
                                variant="outline"
                                onClick={() => setCheckedUserIds([])}
                                disabled={submitting}
                            >
                                Bỏ chọn
                            </Button>
                            <Button
                                size="sm"
                                leftIcon={<Award className="h-4 w-4" />}
                                onClick={openBatchGrantModal}
                                disabled={submitting || rules.length === 0}
                            >
                                Trao huy hiệu hàng loạt
                            </Button>
                        </div>
                    </div>
                )}

                {pageError && (
                    <div className="mt-4 flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-danger">
                        <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
                        <span>{pageError}</span>
                    </div>
                )}

                <div className="mt-4 overflow-x-auto">
                    <table className="w-full min-w-[650px] text-left text-sm">
                        <thead>
                        <tr className="border-b border-border text-xs text-muted">
                            <th className="w-10 px-3 py-3">
                                <input
                                    type="checkbox"
                                    checked={allPageChecked}
                                    onChange={toggleCheckCurrentPage}
                                    aria-label="Chọn tất cả ứng viên trên trang"
                                    className="h-4 w-4 cursor-pointer rounded border-border accent-primary"
                                />
                            </th>
                            <th className="px-3 py-3">Ứng viên</th>
                            <th className="px-3 py-3">Email</th>
                            <th className="px-3 py-3">Lớp</th>
                            <th className="px-3 py-3 text-right">Thao tác</th>
                        </tr>
                        </thead>

                        <tbody>
                        {paginatedCandidates.map((candidate) => {
                            const isSelected =
                                selectedCandidate?.userId === candidate.userId;

                            return (
                                <tr
                                    key={candidate.userId}
                                    className={`border-b border-border-subtle ${
                                        isSelected
                                            ? "bg-primary-light"
                                            : "hover:bg-slate-50"
                                    }`}
                                >
                                    <td className="px-3 py-3">
                                        <input
                                            type="checkbox"
                                            checked={checkedIdSet.has(candidate.userId)}
                                            onChange={() =>
                                                toggleCheckCandidate(candidate.userId)
                                            }
                                            aria-label={`Chọn ${candidate.fullName || candidate.email || candidate.userId}`}
                                            className="h-4 w-4 cursor-pointer rounded border-border accent-primary"
                                        />
                                    </td>

                                    <td className="px-3 py-3 font-medium">
                                        {candidate.fullName || "Chưa cập nhật"}
                                    </td>

                                    <td className="px-3 py-3 text-muted">
                                        {candidate.email || "—"}
                                    </td>

                                    <td className="px-3 py-3">
                                        {candidate.classCode || "—"}
                                    </td>

                                    <td className="px-3 py-3 text-right">
                                        <Button
                                            size="sm"
                                            variant={
                                                isSelected
                                                    ? "secondary"
                                                    : "outline"
                                            }
                                            onClick={() =>
                                                handleSelectCandidate(candidate)
                                            }
                                            disabled={submitting}
                                            title={
                                                isSelected
                                                    ? "Nhấn để bỏ chọn ứng viên này"
                                                    : "Chọn ứng viên để xem huy hiệu"
                                            }
                                        >
                                            {isSelected
                                                ? "Đang chọn"
                                                : "Chọn ứng viên"}
                                        </Button>
                                    </td>
                                </tr>
                            );
                        })}

                        {!loading && filteredCandidates.length === 0 && (
                            <tr>
                                <td
                                    colSpan={5}
                                    className="px-3 py-8 text-center text-muted"
                                >
                                    {pageError
                                        ? "Không thể tải danh sách ứng viên."
                                        : "Không tìm thấy ứng viên."}
                                </td>
                            </tr>
                        )}

                        {loading && (
                            <tr>
                                <td
                                    colSpan={5}
                                    className="px-3 py-8 text-center text-muted"
                                >
                                    <RefreshCw className="mr-2 inline h-4 w-4 animate-spin" />
                                    Đang tìm kiếm ứng viên...
                                </td>
                            </tr>
                        )}
                        </tbody>
                    </table>
                </div>

                {!loading && filteredCandidates.length > 0 && (
                    <div className="mt-4 flex flex-col items-center justify-between gap-3 border-t border-border pt-4 text-xs text-muted sm:flex-row">
                        <div className="flex items-center gap-2">
                            <span>
                                Hiển thị {(safePage - 1) * pageSize + 1}–
                                {Math.min(
                                    safePage * pageSize,
                                    filteredCandidates.length
                                )}{" "}
                                / {filteredCandidates.length} ứng viên
                            </span>
                            <select
                                value={pageSize}
                                onChange={(event) => {
                                    setPageSize(Number(event.target.value));
                                    setPage(1);
                                }}
                                aria-label="Số dòng mỗi trang"
                                className="rounded border border-border bg-surface px-2 py-1 text-xs"
                            >
                                <option value={10}>10 / trang</option>
                                <option value={20}>20 / trang</option>
                                <option value={50}>50 / trang</option>
                            </select>
                        </div>

                        <div className="flex items-center gap-2">
                            <Button
                                size="sm"
                                variant="outline"
                                leftIcon={<ChevronLeft className="h-3.5 w-3.5" />}
                                onClick={() => setPage((p) => Math.max(1, p - 1))}
                                disabled={safePage <= 1}
                            >
                                Trước
                            </Button>
                            <span className="px-2 font-medium text-foreground">
                                Trang {safePage} / {totalPages}
                            </span>
                            <Button
                                size="sm"
                                variant="outline"
                                rightIcon={<ChevronRight className="h-3.5 w-3.5" />}
                                onClick={() =>
                                    setPage((p) => Math.min(totalPages, p + 1))
                                }
                                disabled={safePage >= totalPages}
                            >
                                Sau
                            </Button>
                        </div>
                    </div>
                )}
            </section>

            {/* SELECTED CANDIDATE */}
            {selectedCandidate && (
                <section className="space-y-5 rounded-xl border border-border bg-surface p-5">

                    <div className="flex flex-wrap items-center justify-between gap-3">
                        <div>
                            <h2 className="font-semibold">
                                Quản lý huy hiệu Candidate
                            </h2>

                            <p className="mt-1 text-xs text-muted">
                                {selectedCandidate.fullName || "Chưa cập nhật"}
                                {" • "}
                                {selectedCandidate.email || "—"}
                            </p>
                        </div>

                        <div className="flex flex-wrap items-center gap-2">
                            <Button
                                variant="outline"
                                leftIcon={<X className="h-4 w-4" />}
                                onClick={handleClearSelectedCandidate}
                                disabled={submitting}
                                title="Bỏ chọn và đóng chi tiết huy hiệu"
                            >
                                Đóng
                            </Button>

                            <Button
                                leftIcon={<Award className="h-4 w-4" />}
                                onClick={() => {
                                    setSelectedRuleId("");
                                    setGrantMode("single");
                                    setGrantReason("");
                                    setGrantErrors({});
                                    setGrantModalOpen(true);
                                }}
                                disabled={
                                    rulesLoading ||
                                    rules.length === 0 ||
                                    availableRules.length === 0 ||
                                    historyLoading ||
                                    submitting
                                }
                            >
                                Trao huy hiệu
                            </Button>
                        </div>
                    </div>

                    {historyLoading ? (
                        <div className="py-8 text-center text-sm text-muted">
                            <RefreshCw className="mr-2 inline h-4 w-4 animate-spin" />
                            Đang tải lịch sử huy hiệu...
                        </div>
                    ) : (
                        <>
                            {/* FILTER & SORT FOR CANDIDATE BADGES */}
                            <div className="flex flex-col gap-2.5 rounded-xl border border-border bg-slate-50/70 p-3.5 lg:flex-row lg:items-center">
                                <div className="flex-1 min-w-[200px]">
                                    <Input
                                        value={badgeKeyword}
                                        onChange={(event) => setBadgeKeyword(event.target.value)}
                                        placeholder="Lọc theo mã huy hiệu, kỹ năng hoặc lý do..."
                                        aria-label="Lọc huy hiệu"
                                        leftIcon={<Search className="h-4 w-4" />}
                                    />
                                </div>
                                <div className="flex flex-wrap items-center gap-2">
                                    <span className="inline-flex items-center gap-1 text-xs font-medium text-muted">
                                        <Filter className="h-3.5 w-3.5" /> Lọc:
                                    </span>
                                    <select
                                        value={badgeStatusFilter}
                                        onChange={(event) =>
                                            setBadgeStatusFilter(event.target.value as BadgeStatusFilter)
                                        }
                                        aria-label="Lọc trạng thái huy hiệu"
                                        className="h-9 rounded-lg border border-border bg-surface px-2.5 text-xs font-medium"
                                    >
                                        <option value="ALL">Tất cả trạng thái</option>
                                        <option value="ACTIVE">Đang hiệu lực</option>
                                        <option value="REVOKED">Đã thu hồi</option>
                                    </select>
                                    <select
                                        value={badgeTypeFilter}
                                        onChange={(event) =>
                                            setBadgeTypeFilter(event.target.value as BadgeTypeFilter)
                                        }
                                        aria-label="Lọc loại cấp huy hiệu"
                                        className="h-9 rounded-lg border border-border bg-surface px-2.5 text-xs font-medium"
                                    >
                                        <option value="ALL">Tất cả loại cấp</option>
                                        <option value="MANUAL">Thủ công (ADMIN)</option>
                                        <option value="AUTO">Tự động (Hệ thống)</option>
                                    </select>
                                    <span className="inline-flex items-center gap-1 text-xs font-medium text-muted pl-1">
                                        <ArrowUpDown className="h-3.5 w-3.5" />
                                    </span>
                                    <select
                                        value={badgeSort}
                                        onChange={(event) =>
                                            setBadgeSort(event.target.value as BadgeSortOption)
                                        }
                                        aria-label="Sắp xếp huy hiệu"
                                        className="h-9 rounded-lg border border-border bg-surface px-2.5 text-xs font-medium"
                                    >
                                        <option value="GRANTED_DESC">Ngày cấp mới nhất</option>
                                        <option value="GRANTED_ASC">Ngày cấp cũ nhất</option>
                                        <option value="NAME_ASC">Tên huy hiệu (A → Z)</option>
                                        <option value="NAME_DESC">Tên huy hiệu (Z → A)</option>
                                        <option value="STATUS_ACTIVE_FIRST">Đang hiệu lực trước</option>
                                    </select>
                                    {hasActiveBadgeFilters && (
                                        <Button
                                            size="sm"
                                            variant="outline"
                                            onClick={() => {
                                                setBadgeKeyword("");
                                                setBadgeStatusFilter("ALL");
                                                setBadgeTypeFilter("ALL");
                                                setBadgeSort("GRANTED_DESC");
                                            }}
                                        >
                                            Đặt lại
                                        </Button>
                                    )}
                                </div>
                            </div>

                            {/* ACTIVE BADGES */}
                            {badgeStatusFilter !== "REVOKED" && (
                            <div>
                                <h3 className="mb-3 text-sm font-semibold">
                                    Huy hiệu đang sở hữu ({filteredActiveBadges.length}
                                    {hasActiveBadgeFilters && activeBadges.length !== filteredActiveBadges.length
                                        ? ` / ${activeBadges.length}`
                                        : ""}
                                    )
                                </h3>

                                {filteredActiveBadges.length === 0 ? (
                                    <div className="rounded-lg bg-slate-50 p-4 text-sm text-muted">
                                        {activeBadges.length === 0
                                            ? "Candidate chưa có huy hiệu đang hiệu lực."
                                            : "Không có huy hiệu hiệu lực nào khớp bộ lọc."}
                                    </div>
                                ) : (
                                    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                                        {filteredActiveBadges.map((badge) => (
                                            <div
                                                key={badge.id}
                                                className="rounded-xl border border-border p-4"
                                            >
                                                <div className="flex items-start justify-between gap-2">
                                                    <div className="flex items-center gap-2">
                                                        <Award className="h-6 w-6 shrink-0 text-warning" />

                                                        <div>
                                                            <p className="text-sm font-semibold">
                                                                {getBadgeTitle(badge)}
                                                            </p>

                                                            <p className="text-xs text-muted">
                                                                {badge.grantedType === "MANUAL"
                                                                    ? "ADMIN trao thủ công"
                                                                    : "Hệ thống tự động cấp"}
                                                            </p>
                                                        </div>
                                                    </div>

                                                    <CheckCircle2 className="h-4 w-4 shrink-0 text-success" />
                                                </div>

                                                <p className="mt-3 text-xs text-muted">
                                                    Ngày cấp: {formatDate(badge.grantedAt)}
                                                </p>

                                                <p className="mt-1 text-xs text-muted">
                                                    Lý do: {badge.grantReason || "—"}
                                                </p>

                                                <Button
                                                    size="sm"
                                                    variant="danger"
                                                    className="mt-4 w-full"
                                                    leftIcon={<Ban className="h-4 w-4" />}
                                                    onClick={() => {
                                                        setRevokeTarget(badge);
                                                        setRevokeReason("");
                                                        setRevokeError("");
                                                    }}
                                                    disabled={submitting}
                                                >
                                                    Thu hồi huy hiệu
                                                </Button>
                                            </div>
                                        ))}
                                    </div>
                                )}
                            </div>
                            )}

                            {/* HISTORY */}
                            <div>
                                <h3 className="mb-3 flex items-center gap-2 text-sm font-semibold">
                                    <Clock className="h-4 w-4" />
                                    Lịch sử trao và thu hồi ({filteredBadges.length}
                                    {hasActiveBadgeFilters && displayedHistory.length !== filteredBadges.length
                                        ? ` / ${displayedHistory.length}`
                                        : ""}
                                    )
                                </h3>

                                <div className="overflow-x-auto">
                                    <table className="w-full min-w-[850px] text-left text-sm">
                                        <thead>
                                        <tr className="border-b border-border text-xs text-muted">
                                            <th className="px-3 py-3">Huy hiệu</th>
                                            <th className="px-3 py-3">Loại cấp</th>
                                            <th className="px-3 py-3">Ngày cấp</th>
                                            <th className="px-3 py-3">Lý do cấp</th>
                                            <th className="px-3 py-3">Ngày thu hồi</th>
                                            <th className="px-3 py-3">Lý do thu hồi</th>
                                            <th className="px-3 py-3">Trạng thái</th>
                                        </tr>
                                        </thead>

                                        <tbody>
                                        {filteredBadges.map((badge) => (
                                            <tr
                                                key={badge.id}
                                                className="border-b border-border-subtle"
                                            >
                                                <td className="px-3 py-3 font-medium">
                                                    {getBadgeTitle(badge)}
                                                </td>

                                                <td className="px-3 py-3">
                                                    {badge.grantedType === "MANUAL"
                                                        ? "Thủ công"
                                                        : "Tự động"}
                                                </td>

                                                <td className="px-3 py-3 text-xs">
                                                    {formatDate(badge.grantedAt)}
                                                </td>

                                                <td className="max-w-[180px] px-3 py-3 text-xs">
                                                    {badge.grantReason || "—"}
                                                </td>

                                                <td className="px-3 py-3 text-xs">
                                                    {formatDate(badge.revokedAt)}
                                                </td>

                                                <td className="max-w-[180px] px-3 py-3 text-xs">
                                                    {badge.revokeReason || "—"}
                                                </td>

                                                <td className="px-3 py-3">
                                                    {badge.active ? (
                                                        <span className="text-xs font-medium text-success">
                                                                Đang hiệu lực
                                                            </span>
                                                    ) : (
                                                        <span className="text-xs font-medium text-danger">
                                                                Đã thu hồi
                                                            </span>
                                                    )}
                                                </td>
                                            </tr>
                                        ))}

                                        {filteredBadges.length === 0 && (
                                            <tr>
                                                <td
                                                    colSpan={7}
                                                    className="px-3 py-6 text-center text-muted"
                                                >
                                                    {displayedHistory.length === 0
                                                        ? "Chưa có lịch sử huy hiệu."
                                                        : "Không có bản ghi nào khớp bộ lọc hiện tại."}
                                                </td>
                                            </tr>
                                        )}
                                        </tbody>
                                    </table>
                                </div>
                            </div>

                            {/* REVOKED BADGE SUMMARY */}
                            {inactiveBadges.length > 0 && (
                                <p className="text-xs text-muted">
                                    Tổng số huy hiệu đã thu hồi: {inactiveBadges.length}
                                </p>
                            )}

                            {/* SKILL SCORES & MANUAL ADJUSTMENT (DG-03) */}
                            <div className="border-t border-border pt-5 space-y-4">
                                <div className="flex flex-wrap items-center justify-between gap-2">
                                    <div>
                                        <h3 className="flex items-center gap-2 text-sm font-semibold">
                                            <SlidersHorizontal className="h-4 w-4 text-primary" />
                                            Điều chỉnh điểm kỹ năng tổng hợp (Admin)
                                        </h3>
                                        <p className="text-xs text-muted mt-0.5">
                                            Điểm chỉnh tay được bảo toàn khi đồng bộ nguồn cho tới khi Admin gỡ bỏ; huy hiệu tự động sẽ được xét lại ngay sau khi lưu.
                                        </p>
                                    </div>
                                    {competency && (
                                        <div className="rounded-lg bg-slate-100 px-3 py-1.5 text-xs font-semibold text-foreground">
                                            Tổng hợp: {competency.overallScore}/100 ({competency.level})
                                        </div>
                                    )}
                                </div>

                                {competencyLoading ? (
                                    <p className="text-xs text-muted">Đang tải điểm kỹ năng...</p>
                                ) : !competency || competency.skills.length === 0 ? (
                                    <div className="rounded-lg bg-slate-50 p-4 text-sm text-muted">
                                        Candidate chưa có dữ liệu điểm kỹ năng để điều chỉnh.
                                    </div>
                                ) : (
                                    <div className="overflow-x-auto">
                                        <table className="w-full min-w-[780px] text-left text-sm">
                                            <thead>
                                                <tr className="border-b border-border text-xs text-muted">
                                                    <th className="px-3 py-2.5">Kỹ năng</th>
                                                    <th className="px-3 py-2.5">Điểm hiện tại</th>
                                                    <th className="px-3 py-2.5">Đóng góp nguồn</th>
                                                    <th className="px-3 py-2.5">Trạng thái</th>
                                                    <th className="px-3 py-2.5 text-right">Thao tác</th>
                                                </tr>
                                            </thead>
                                            <tbody>
                                                {competency.skills.map((skill) => (
                                                    <tr key={skill.skillId} className="border-b border-border last:border-b-0">
                                                        <td className="px-3 py-2.5">
                                                            <p className="font-medium">{skill.skillName}</p>
                                                            <p className="text-xs text-muted">{skill.skillCode}</p>
                                                        </td>
                                                        <td className="px-3 py-2.5 font-semibold">
                                                            {skill.verifiedScore ?? "—"} / 100{" "}
                                                            <span className="text-xs font-normal text-muted">({skill.level})</span>
                                                        </td>
                                                        <td className="px-3 py-2.5">
                                                            <div className="flex flex-wrap gap-1">
                                                                {skill.contributions.length > 0 ? (
                                                                    skill.contributions.map((c) => (
                                                                        <span
                                                                            key={c.source}
                                                                            className="rounded border border-border bg-slate-50 px-1.5 py-0.5 text-[11px]"
                                                                        >
                                                                            {c.source}: {c.score} ({c.effectiveSharePercent}%)
                                                                        </span>
                                                                    ))
                                                                ) : (
                                                                    <span className="text-xs text-muted">—</span>
                                                                )}
                                                            </div>
                                                        </td>
                                                        <td className="px-3 py-2.5 text-xs">
                                                            {skill.manuallyAdjusted ? (
                                                                <div className="space-y-0.5">
                                                                    <span className="inline-block rounded bg-amber-100 px-2 py-0.5 font-medium text-amber-800">
                                                                        Đang chỉnh tay
                                                                    </span>
                                                                    {skill.adjustmentReason && (
                                                                        <p className="text-muted line-clamp-1">{skill.adjustmentReason}</p>
                                                                    )}
                                                                </div>
                                                            ) : (
                                                                <span className="text-muted">Tính tự động</span>
                                                            )}
                                                        </td>
                                                        <td className="px-3 py-2.5 text-right">
                                                            <div className="inline-flex items-center gap-2">
                                                                <Button
                                                                    size="sm"
                                                                    variant="outline"
                                                                    leftIcon={<SlidersHorizontal className="h-3.5 w-3.5" />}
                                                                    onClick={() => {
                                                                        setAdjustTarget(skill);
                                                                        setAdjustScoreValue(
                                                                            skill.verifiedScore !== null ? String(skill.verifiedScore) : ""
                                                                        );
                                                                        setAdjustReason("");
                                                                        setAdjustError("");
                                                                    }}
                                                                    disabled={submitting}
                                                                >
                                                                    Chỉnh điểm
                                                                </Button>
                                                                {skill.manuallyAdjusted && (
                                                                    <Button
                                                                        size="sm"
                                                                        variant="danger"
                                                                        leftIcon={<Undo2 className="h-3.5 w-3.5" />}
                                                                        onClick={() => {
                                                                            setRemoveTarget(skill);
                                                                            setRemoveReason("");
                                                                            setRemoveError("");
                                                                        }}
                                                                        disabled={submitting}
                                                                    >
                                                                        Gỡ chỉnh tay
                                                                    </Button>
                                                                )}
                                                            </div>
                                                        </td>
                                                    </tr>
                                                ))}
                                            </tbody>
                                        </table>
                                    </div>
                                )}

                                {adjustments.length > 0 && (
                                    <div className="pt-2">
                                        <h4 className="mb-2 text-xs font-semibold uppercase tracking-wider text-muted">
                                            Lịch sử chỉnh điểm kỹ năng ({adjustments.length})
                                        </h4>
                                        <div className="overflow-x-auto">
                                            <table className="w-full min-w-[700px] text-left text-xs">
                                                <thead>
                                                    <tr className="border-b border-border text-muted">
                                                        <th className="px-3 py-2">Kỹ năng</th>
                                                        <th className="px-3 py-2">Điểm cũ → mới</th>
                                                        <th className="px-3 py-2">Lý do</th>
                                                        <th className="px-3 py-2">Thời gian tạo</th>
                                                        <th className="px-3 py-2">Trạng thái</th>
                                                    </tr>
                                                </thead>
                                                <tbody>
                                                    {adjustments.map((adj) => (
                                                        <tr key={adj.id} className="border-b border-border last:border-b-0">
                                                            <td className="px-3 py-2 font-medium">
                                                                {adj.skillName || adj.skillCode || adj.skillId}
                                                            </td>
                                                            <td className="px-3 py-2 font-semibold">
                                                                {adj.oldScore ?? "—"} → {adj.newScore}
                                                            </td>
                                                            <td className="px-3 py-2">{adj.reason}</td>
                                                            <td className="px-3 py-2">{formatDate(adj.createdAt)}</td>
                                                            <td className="px-3 py-2">
                                                                {adj.active ? (
                                                                    <span className="rounded-full bg-amber-100 px-2 py-0.5 font-medium text-amber-800">
                                                                        Đang áp dụng
                                                                    </span>
                                                                ) : (
                                                                    <span className="rounded-full bg-slate-100 px-2 py-0.5 text-slate-600">
                                                                        Đã gỡ ({formatDate(adj.removedAt)})
                                                                    </span>
                                                                )}
                                                            </td>
                                                        </tr>
                                                    ))}
                                                </tbody>
                                            </table>
                                        </div>
                                    </div>
                                )}
                            </div>
                        </>
                    )}
                </section>
            )}

            {/* GRANT MODAL */}
            <Modal
                isOpen={grantModalOpen}
                onClose={() => {
                    if (!submitting) {
                        setGrantModalOpen(false);
                    }
                }}
                title={
                    grantMode === "batch"
                        ? "Trao huy hiệu hàng loạt"
                        : "Trao huy hiệu cho Candidate"
                }
                description={
                    grantMode === "batch"
                        ? `Áp dụng cho ${checkedUserIds.length} ứng viên đã chọn`
                        : selectedCandidate?.fullName || "Candidate được chọn"
                }
                closeOnOverlayClick={!submitting}
                footer={
                    <>
                        <Button
                            variant="outline"
                            onClick={() => setGrantModalOpen(false)}
                            disabled={submitting}
                        >
                            Hủy
                        </Button>

                        <Button
                            onClick={() => void handleGrant()}
                            isLoading={submitting}
                        >
                            Xác nhận trao
                        </Button>
                    </>
                }
            >
                <div className="space-y-4">
                    <div>
                        <label className="mb-2 block text-sm font-medium">
                            Chọn huy hiệu
                        </label>

                        <select
                            value={selectedRuleId}
                            onChange={(event) => {
                                setSelectedRuleId(event.target.value);
                                if (grantErrors.ruleId) {
                                    setGrantErrors((prev) => ({ ...prev, ruleId: undefined }));
                                }
                            }}
                            disabled={submitting || rulesLoading}
                            aria-invalid={grantErrors.ruleId ? true : undefined}
                            className={`w-full rounded-lg border bg-surface px-3 py-2 text-sm outline-none ${
                                grantErrors.ruleId
                                    ? "border-danger focus:border-danger"
                                    : "border-border focus:border-primary"
                            }`}
                        >
                            <option value="">
                                -- Chọn huy hiệu --
                            </option>

                            {availableRules.map((rule) => (
                                <option
                                    key={rule.id}
                                    value={rule.id}
                                >
                                    {rule.code}
                                    {rule.skillName
                                        ? ` – ${rule.skillName}`
                                        : ""}
                                </option>
                            ))}
                        </select>

                        {grantErrors.ruleId && (
                            <p className="mt-1.5 text-xs font-medium text-danger" role="alert">
                                {grantErrors.ruleId}
                            </p>
                        )}

                        {availableRules.length === 0 && (
                            <p className="mt-2 text-xs text-muted">
                                Candidate đã sở hữu tất cả huy hiệu hiện có.
                            </p>
                        )}
                    </div>

                    {selectedRule && (
                        <div className="rounded-lg bg-slate-50 p-3 text-xs text-muted">
                            <p>
                                Kỹ năng: {selectedRule.skillName || "Không giới hạn"}
                            </p>

                            <p>
                                Điểm tối thiểu:{" "}
                                {selectedRule.minScore ?? "Không yêu cầu"}
                            </p>

                            <p>
                                Yêu cầu nhiệm vụ thực tập:{" "}
                                {selectedRule.needInternshipTask ? "Có" : "Không"}
                            </p>
                        </div>
                    )}

                    <div>
                        <label className="mb-2 block text-sm font-medium">
                            Lý do trao huy hiệu *
                        </label>

                        <textarea
                            value={grantReason}
                            onChange={(event) => {
                                setGrantReason(event.target.value);
                                if (grantErrors.reason) {
                                    setGrantErrors((prev) => ({ ...prev, reason: undefined }));
                                }
                            }}
                            disabled={submitting}
                            rows={4}
                            maxLength={1000}
                            placeholder="Nhập lý do trao huy hiệu..."
                            aria-invalid={grantErrors.reason ? true : undefined}
                            className={`w-full rounded-lg border bg-surface p-3 text-sm outline-none ${
                                grantErrors.reason
                                    ? "border-danger focus:border-danger"
                                    : "border-border focus:border-primary"
                            }`}
                        />

                        {grantErrors.reason && (
                            <p className="mt-1 text-xs font-medium text-danger" role="alert">
                                {grantErrors.reason}
                            </p>
                        )}

                        <p className="mt-1 text-right text-xs text-muted">
                            {grantReason.length}/1000
                        </p>
                    </div>
                </div>
            </Modal>

            {/* REVOKE MODAL */}
            <Modal
                isOpen={!!revokeTarget}
                onClose={() => {
                    if (!submitting) {
                        setRevokeTarget(null);
                    }
                }}
                title="Thu hồi huy hiệu"
                description={
                    revokeTarget
                        ? getBadgeTitle(revokeTarget)
                        : undefined
                }
                closeOnOverlayClick={!submitting}
                footer={
                    <>
                        <Button
                            variant="outline"
                            onClick={() => setRevokeTarget(null)}
                            disabled={submitting}
                        >
                            Hủy
                        </Button>

                        <Button
                            variant="danger"
                            onClick={() => void handleRevoke()}
                            isLoading={submitting}
                        >
                            Xác nhận thu hồi
                        </Button>
                    </>
                }
            >
                <div>
                    <label className="mb-2 block text-sm font-medium">
                        Lý do thu hồi *
                    </label>

                    <textarea
                        value={revokeReason}
                        onChange={(event) => {
                            setRevokeReason(event.target.value);
                            if (revokeError) setRevokeError("");
                        }}
                        disabled={submitting}
                        rows={4}
                        maxLength={1000}
                        placeholder="Nhập lý do thu hồi huy hiệu..."
                        aria-invalid={revokeError ? true : undefined}
                        className={`w-full rounded-lg border bg-surface p-3 text-sm outline-none ${
                            revokeError
                                ? "border-danger focus:border-danger"
                                : "border-border focus:border-primary"
                        }`}
                    />

                    {revokeError && (
                        <p className="mt-1 text-xs font-medium text-danger" role="alert">
                            {revokeError}
                        </p>
                    )}

                    <p className="mt-1 text-right text-xs text-muted">
                        {revokeReason.length}/1000
                    </p>
                </div>
            </Modal>

            {/* ADJUST SKILL SCORE MODAL */}
            <Modal
                isOpen={!!adjustTarget}
                onClose={() => {
                    if (!submitting) setAdjustTarget(null);
                }}
                title="Chỉnh sửa điểm kỹ năng (Admin)"
                description={adjustTarget ? `${adjustTarget.skillName} (${adjustTarget.skillCode})` : undefined}
                closeOnOverlayClick={!submitting}
                footer={
                    <>
                        <Button variant="outline" onClick={() => setAdjustTarget(null)} disabled={submitting}>
                            Hủy
                        </Button>
                        <Button onClick={() => void handleAdjustSkillScore()} isLoading={submitting}>
                            Lưu điểm chỉnh tay
                        </Button>
                    </>
                }
            >
                <div className="space-y-4">
                    <div>
                        <label className="mb-1.5 block text-sm font-medium">Điểm mới (0 - 100) *</label>
                        <Input
                            type="number"
                            min={0}
                            max={100}
                            value={adjustScoreValue}
                            onChange={(e) => {
                                setAdjustScoreValue(e.target.value);
                                if (adjustError) setAdjustError("");
                            }}
                            disabled={submitting}
                        />
                    </div>
                    <div>
                        <label className="mb-1.5 block text-sm font-medium">Lý do điều chỉnh *</label>
                        <textarea
                            value={adjustReason}
                            onChange={(e) => {
                                setAdjustReason(e.target.value);
                                if (adjustError) setAdjustError("");
                            }}
                            disabled={submitting}
                            rows={3}
                            maxLength={1000}
                            placeholder="Nhập lý do điều chỉnh điểm kỹ năng..."
                            className="w-full rounded-lg border border-border bg-surface p-3 text-sm outline-none focus:border-primary"
                        />
                    </div>
                    {adjustError && (
                        <p className="text-xs font-medium text-danger" role="alert">
                            {adjustError}
                        </p>
                    )}
                </div>
            </Modal>

            {/* REMOVE MANUAL ADJUSTMENT MODAL */}
            <Modal
                isOpen={!!removeTarget}
                onClose={() => {
                    if (!submitting) setRemoveTarget(null);
                }}
                title="Gỡ bỏ điểm chỉnh tay"
                description={removeTarget ? `${removeTarget.skillName} (${removeTarget.skillCode})` : undefined}
                closeOnOverlayClick={!submitting}
                footer={
                    <>
                        <Button variant="outline" onClick={() => setRemoveTarget(null)} disabled={submitting}>
                            Hủy
                        </Button>
                        <Button variant="danger" onClick={() => void handleRemoveAdjustment()} isLoading={submitting}>
                            Xác nhận gỡ
                        </Button>
                    </>
                }
            >
                <div className="space-y-3">
                    <p className="text-xs text-muted">
                        Sau khi gỡ bỏ, điểm kỹ năng sẽ được tính lại theo công thức trọng số nguồn từ các bằng chứng hiện có.
                    </p>
                    <div>
                        <label className="mb-1.5 block text-sm font-medium">Lý do gỡ bỏ *</label>
                        <textarea
                            value={removeReason}
                            onChange={(e) => {
                                setRemoveReason(e.target.value);
                                if (removeError) setRemoveError("");
                            }}
                            disabled={submitting}
                            rows={3}
                            maxLength={1000}
                            placeholder="Nhập lý do gỡ bỏ điểm chỉnh tay..."
                            className="w-full rounded-lg border border-border bg-surface p-3 text-sm outline-none focus:border-primary"
                        />
                    </div>
                    {removeError && (
                        <p className="text-xs font-medium text-danger" role="alert">
                            {removeError}
                        </p>
                    )}
                </div>
            </Modal>
        </div>
    );
}

export default AdminBadgesPage;
