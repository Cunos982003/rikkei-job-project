import { useEffect } from "react";
import {
    Card,
    CardContent,
    CardHeader,
    CardTitle,
} from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { Separator } from "@/components/ui/separator";
import {
    ArrowRight,
    Briefcase,
    CalendarDays,
    CheckCircle2,
    FolderKanban,
    GraduationCap,
    RefreshCw,
    UserRound,
    ShieldCheck,
} from "lucide-react";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { candidateKeys } from "@/api/queryKeys";
import { internshipsApi } from "@/api/endpoints/internships.api";
import { InternHeaderBanner } from "@/components/hr/InternHeaderBanner";
import { useInternships } from "../hooks/useInternships";
import { useAuthStore, normalizeRole } from "@/store/useAuthStore";

interface RawInternshipTask {
    id?: string;
    title?: string;
    acceptedScore?: number | null;
    accepted_score?: number | null;
    acceptedAt?: string | null;
    accepted_at?: string | null;
}

interface RawInternshipItem {
    id?: string;
    internName?: string;
    batchName?: string;
    batch_name?: string;
    topicName?: string;
    topic_name?: string;
    groupName?: string;
    group_name?: string;
    jobTitle?: string | null;
    job_title?: string | null;
    companyName?: string | null;
    company_name?: string | null;
    mentorName?: string | null;
    mentor_name?: string | null;
    mentorEmail?: string;
    mentor_email?: string;
    startDate?: string | null;
    start_date?: string | null;
    endDate?: string | null;
    end_date?: string | null;
    finalScore?: number | null;
    final_score?: number | null;
    status?: string | null;
    tasks?: RawInternshipTask[];
}

interface InternshipBlockProps {
    userId?: string;
    internName?: string;
    itemsOverride?: unknown[];
    readOnly?: boolean;
    hideOnError?: boolean;
    variant?: "full" | "summary";
    highlightId?: string | null;
    onViewDetail?: (internshipId: string) => void;
}

function formatFinalScore(score?: number | null): string {
    if (score == null) return "Chưa có điểm";
    return score <= 10 ? `${score}/10` : `${score}/100`;
}

function formatDate(value?: string | null): string {
    if (!value) return "Chưa cập nhật";
    const parsed = new Date(value);
    if (Number.isNaN(parsed.getTime())) return value;
    return parsed.toLocaleDateString("vi-VN");
}

export function InternshipBlock({
    userId,
    internName,
    itemsOverride,
    readOnly = false,
    hideOnError = false,
    variant = "full",
    highlightId = null,
    onViewDetail,
}: InternshipBlockProps) {
    const queryClient = useQueryClient();
    const authUser = useAuthStore((s) => s.user);
    const effectiveUserId = userId || authUser?.id;
    const displayName = internName || authUser?.fullName || authUser?.email || "Ứng viên";
    const isOwnCandidateView =
        !readOnly &&
        !itemsOverride &&
        normalizeRole(authUser?.role) === "CANDIDATE" &&
        (!userId || userId === authUser?.id);

    const { data: queryData, isLoading: queryLoading, isError: queryError, refetch, isFetching } = useInternships(
        itemsOverride ? undefined : userId,
        { enabled: !itemsOverride, silentError: readOnly || hideOnError }
    );
    const { data: activeInternshipRes, refetch: refetchActiveInternship } = useQuery({
        queryKey: ["candidate", "active-internship"],
        queryFn: () => internshipsApi.getMyActiveInternship().catch(() => null),
        enabled: isOwnCandidateView,
        staleTime: 30_000,
    });
    const activeInternship = activeInternshipRes?.data?.hasActiveInternship
        ? activeInternshipRes.data
        : null;

    const data = itemsOverride ?? queryData;
    const isLoading = itemsOverride ? false : queryLoading;
    const isError = itemsOverride ? false : queryError;
    const rawCount = Array.isArray(data) ? data.length : 0;

    useEffect(() => {
        if (variant !== "full" || !highlightId || isLoading || isError) return;
        const el = document.getElementById(`internship-${highlightId}`);
        if (el && typeof el.scrollIntoView === "function") {
            el.scrollIntoView({ behavior: "smooth", block: "center" });
        }
    }, [variant, highlightId, isLoading, isError, rawCount]);

    if (hideOnError && isError) {
        return null;
    }

    const handleRefresh = async () => {
        await Promise.all([
            refetch(),
            isOwnCandidateView ? refetchActiveInternship() : Promise.resolve(),
        ]);
        await Promise.all([
            queryClient.invalidateQueries({ queryKey: ["mySkills"] }),
            queryClient.invalidateQueries({ queryKey: ["myPortfolio"] }),
            queryClient.invalidateQueries({ queryKey: ["candidate", "active-internship"] }),
            queryClient.invalidateQueries({ queryKey: candidateKeys.skills.byUser(effectiveUserId) }),
            queryClient.invalidateQueries({ queryKey: candidateKeys.profile.portfolio(effectiveUserId) }),
            queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() }),
        ]);
    };
    const internships = ((data ?? []) as unknown as RawInternshipItem[]).map((raw, idx) => ({
        id: raw.id || String(idx),
        internName: raw.internName || displayName,
        batchId: (raw as { batchId?: string; batch_id?: string }).batchId ?? (raw as { batch_id?: string }).batch_id ?? null,
        batchName: raw.batchName ?? raw.batch_name ?? "Đợt thực tập IOC",
        topicName: raw.topicName ?? raw.topic_name ?? "Chưa cập nhật đề tài",
        groupName: raw.groupName ?? raw.group_name ?? "Chưa cập nhật nhóm",
        jobTitle: raw.jobTitle ?? raw.job_title ?? null,
        companyName: raw.companyName ?? raw.company_name ?? null,
        mentorName: raw.mentorName ?? raw.mentor_name ?? null,
        mentorEmail: raw.mentorEmail ?? raw.mentor_email ?? "Chưa cập nhật",
        startDate: formatDate(raw.startDate ?? raw.start_date),
        endDate: formatDate(raw.endDate ?? raw.end_date),
        finalScore: raw.finalScore ?? raw.final_score ?? null,
        status: raw.status ?? null,
        tasks: (raw.tasks ?? []).map((t, tIdx) => ({
            id: t.id || `${idx}-${tIdx}`,
            title: t.title || "Task nghiệm thu",
            acceptedScore: t.acceptedScore ?? t.accepted_score ?? null,
            acceptedAt: t.acceptedAt ?? t.accepted_at ?? null,
        })),
    }));

    const hasMatchingActiveInList = Boolean(
        activeInternship &&
        internships.some((item) => {
            const sameBatch =
                activeInternship.batchId &&
                item.batchId &&
                item.batchId.trim().toLowerCase() === activeInternship.batchId.trim().toLowerCase();
            const sameJobTitle =
                activeInternship.jobTitle &&
                item.jobTitle &&
                item.jobTitle.trim().toLowerCase() === activeInternship.jobTitle.trim().toLowerCase();
            return Boolean(sameBatch || sameJobTitle);
        })
    );
    const pendingActiveInternship =
        activeInternship && !hasMatchingActiveInList ? activeInternship : null;

    return (
        <Card className="mt-6 overflow-hidden">
            <CardHeader className="border-b border-border-subtle pb-4">
                <div className="flex items-center justify-between gap-3">
                    <div>
                        <CardTitle className="flex items-center gap-2 text-lg text-foreground">
                            <GraduationCap className="h-5 w-5 text-primary" />
                            Thực tập IOC
                        </CardTitle>
                        <p className="mt-1 text-sm text-muted">
                            Lịch sử thực tập, dự án và kết quả nghiệm thu
                        </p>
                    </div>

                    {!readOnly && (
                        <button
                            type="button"
                            onClick={() => void handleRefresh()}
                            disabled={isFetching}
                            className="inline-flex items-center gap-2 rounded-lg border border-border-subtle bg-surface px-3 py-2 text-sm text-foreground hover:bg-slate-50 disabled:opacity-50 transition-colors"
                        >
                            <RefreshCw
                                className={`h-4 w-4 ${isFetching ? "animate-spin" : ""}`}
                            />
                            Làm mới
                        </button>
                    )}
                </div>
            </CardHeader>

            <CardContent className="space-y-4 pt-6">
                {isLoading && (
                    <>
                        <Skeleton className="h-32 w-full rounded-xl" />
                        <Skeleton className="h-32 w-full rounded-xl" />
                    </>
                )}

                {isError && (
                    <div className="rounded-xl border border-destructive/30 bg-destructive/5 p-5 text-center">
                        <p className="font-medium text-destructive">
                            Không thể tải dữ liệu thực tập IOC
                        </p>
                        <p className="mt-1 text-sm text-muted-foreground">
                            Vui lòng kiểm tra kết nối Backend rồi thử lại.
                        </p>
                    </div>
                )}

                {!isLoading && !isError && pendingActiveInternship && (
                    <section className="rounded-xl border border-amber-500/40 bg-amber-500/10 p-4 sm:p-5 space-y-2.5">
                        <div className="flex flex-wrap items-center justify-between gap-2">
                            <div className="flex items-center gap-2">
                                <Briefcase className="h-4 w-4 text-amber-500 shrink-0" />
                                <h3 className="text-sm font-semibold text-foreground">
                                    Vị trí thực tập đang tham gia:{" "}
                                    <span className="text-primary">
                                        {pendingActiveInternship.jobTitle || pendingActiveInternship.batchId || "Thực tập hiện tại"}
                                    </span>
                                </h3>
                            </div>
                            <Badge variant="outline" className="border-amber-500/50 text-amber-400">
                                {pendingActiveInternship.source === "HIRED_RECRUITMENT"
                                    ? "Đã trúng tuyển · Chờ ghép đợt IOC"
                                    : `Đang thực tập${pendingActiveInternship.batchId ? ` (${pendingActiveInternship.batchId})` : ""}`}
                            </Badge>
                        </div>
                        <p className="text-xs text-muted leading-relaxed">
                            {pendingActiveInternship.source === "HIRED_RECRUITMENT"
                                ? "Bạn đã nhận Offer / trúng tuyển vị trí thực tập này. Thông tin đợt thực tập IOC, nhóm, mentor và danh sách task nghiệm thu sẽ tự động hiển thị tại đây sau khi Cán bộ vận hành hoàn tất ghép đợt."
                                : "Đợt thực tập này đang hoạt động trên hệ thống tuyển dụng và sẽ tự động đồng bộ chi tiết nhiệm vụ nghiệm thu ngay khi dữ liệu từ lms-pm được cập nhật."}
                        </p>
                    </section>
                )}

                {!isLoading && !isError && internships.length === 0 && !pendingActiveInternship && (
                    <div className="rounded-xl border border-dashed p-8 text-center">
                        <GraduationCap className="mx-auto h-10 w-10 text-muted-foreground" />
                        <p className="mt-3 font-medium">Chưa có dữ liệu thực tập IOC</p>
                    </div>
                )}

                {!isLoading &&
                    !isError &&
                    internships.map((item) => {
                        if (variant === "summary") {
                            return (
                                <section
                                    key={item.id}
                                    className="rounded-xl border border-border-subtle bg-surface/60 p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 hover:border-primary/40 transition-colors"
                                >
                                    <div className="space-y-2 min-w-0 flex-1">
                                        <div className="flex flex-wrap items-center gap-2">
                                            <span className="inline-flex items-center gap-1.5 text-sm font-bold text-foreground">
                                                <GraduationCap className="h-4 w-4 text-primary shrink-0" />
                                                {item.batchName}
                                            </span>
                                            <Badge
                                                variant="outline"
                                                className="border-primary/30 bg-primary/10 text-primary font-semibold"
                                            >
                                                Điểm: {formatFinalScore(item.finalScore)}
                                            </Badge>
                                        </div>
                                        <div className="flex flex-wrap items-center gap-x-5 gap-y-1.5 text-xs text-muted">
                                            <span className="inline-flex items-center gap-1.5 text-foreground/90">
                                                <FolderKanban className="h-3.5 w-3.5 text-muted shrink-0" />
                                                <span className="font-medium">{item.topicName}</span>
                                            </span>
                                            <span className="inline-flex items-center gap-1.5">
                                                <CalendarDays className="h-3.5 w-3.5 text-muted shrink-0" />
                                                <span>
                                                    {item.startDate} - {item.endDate}
                                                </span>
                                            </span>
                                        </div>
                                    </div>

                                    <button
                                        type="button"
                                        onClick={() => {
                                            if (onViewDetail) {
                                                onViewDetail(item.id);
                                            }
                                        }}
                                        className="inline-flex items-center justify-center gap-1.5 rounded-lg border border-border-subtle bg-surface px-3.5 py-2 text-xs font-semibold text-foreground hover:border-primary/50 hover:text-primary transition-colors cursor-pointer shrink-0 self-start sm:self-center"
                                    >
                                        <span>Chi tiết</span>
                                        <ArrowRight className="h-3.5 w-3.5" />
                                    </button>
                                </section>
                            );
                        }

                        const acceptedTasks = item.tasks ?? [];
                        const isHighlighted = Boolean(highlightId && highlightId === item.id);

                        return (
                            <section
                                key={item.id}
                                id={`internship-${item.id}`}
                                className={`space-y-5 rounded-xl border p-4 sm:p-6 bg-slate-50/50 transition-all ${
                                    isHighlighted
                                        ? "border-primary/60 ring-2 ring-primary/30"
                                        : "border-border-subtle"
                                }`}
                            >
                                {/* Banner thực tập */}
                                <div className="w-full">
                                    <InternHeaderBanner
                                        internName={item.internName}
                                        batchName={item.batchName}
                                        mentorEmail={item.mentorEmail}
                                        mentorName={item.mentorName}
                                        jobTitle={item.jobTitle}
                                        companyName={item.companyName}
                                        finalScore={item.finalScore}
                                        status={item.status}
                                    />
                                </div>

                                {/* THÔNG TIN CHI TIẾT */}
                                <div className="grid gap-4 text-sm sm:grid-cols-2 pt-2">
                                    {(item.jobTitle || item.companyName) && (
                                        <div className="flex items-start gap-3 sm:col-span-2">
                                            <div className="p-2 bg-slate-100 rounded-lg shrink-0">
                                                <Briefcase className="h-4 w-4 text-muted" />
                                            </div>
                                            <div>
                                                <p className="text-muted font-medium mb-0.5">Vị trí tuyển dụng / Doanh nghiệp</p>
                                                <p className="font-semibold text-foreground">
                                                    {item.jobTitle || "Thực tập IOC"}
                                                    {item.companyName ? ` • ${item.companyName}` : ""}
                                                </p>
                                            </div>
                                        </div>
                                    )}
                                    <div className="flex items-start gap-3">
                                        <div className="p-2 bg-slate-100 rounded-lg shrink-0">
                                            <FolderKanban className="h-4 w-4 text-muted" />
                                        </div>
                                        <div>
                                            <p className="text-muted font-medium mb-0.5">Đề tài / Dự án</p>
                                            <p className="font-semibold text-foreground">{item.topicName}</p>
                                        </div>
                                    </div>

                                    <div className="flex items-start gap-3">
                                        <div className="p-2 bg-slate-100 rounded-lg shrink-0">
                                            <UserRound className="h-4 w-4 text-muted" />
                                        </div>
                                        <div>
                                            <p className="text-muted font-medium mb-0.5">Nhóm thực tập</p>
                                            <p className="font-semibold text-foreground">{item.groupName}</p>
                                        </div>
                                    </div>

                                    <div className="flex items-start gap-3">
                                        <div className="p-2 bg-slate-100 rounded-lg shrink-0">
                                            <CalendarDays className="h-4 w-4 text-muted" />
                                        </div>
                                        <div>
                                            <p className="text-muted font-medium mb-0.5">Thời gian</p>
                                            <p className="font-semibold text-foreground">
                                                {item.startDate} – {item.endDate}
                                            </p>
                                        </div>
                                    </div>

                                    <div className="flex items-start gap-3">
                                        <div className="p-2 bg-primary-light rounded-lg shrink-0">
                                            <CheckCircle2 className="h-4 w-4 text-primary" />
                                        </div>
                                        <div>
                                            <p className="text-muted font-medium mb-0.5">
                                                Task đã nghiệm thu
                                            </p>
                                            <p className="font-bold text-primary text-base">
                                                {acceptedTasks.length} task
                                            </p>
                                        </div>
                                    </div>
                                </div>

                                <Separator className="my-2" />

                                {/* DANH SÁCH TASK */}
                                <div className="space-y-3">
                                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                                        <p className="text-sm font-bold text-foreground">
                                            Danh sách task nghiệm thu
                                        </p>
                                        <Badge variant="outline" className="w-fit bg-emerald-50 text-emerald-700 border-emerald-200 gap-1">
                                            <ShieldCheck className="w-3 h-3" /> Đã xác thực từ lms-pm
                                        </Badge>
                                    </div>

                                    {acceptedTasks.length > 0 ? (
                                        <div className="space-y-2">
                                            {acceptedTasks.map((task) => (
                                                <div
                                                    key={task.id}
                                                    className="flex flex-col justify-between gap-2 rounded-lg bg-surface p-3 sm:flex-row sm:items-center border border-border-subtle"
                                                >
                                                    <div>
                                                        <p className="text-sm font-semibold text-foreground">{task.title}</p>
                                                        <p className="mt-1 text-xs text-muted">
                                                            Nghiệm thu: {task.acceptedAt ? new Date(task.acceptedAt).toLocaleDateString("vi-VN") : "Chưa cập nhật"}
                                                        </p>
                                                    </div>
                                                    <Badge variant="secondary" className="w-fit bg-primary-light text-primary border border-primary-border">
                                                        {task.acceptedScore} điểm
                                                    </Badge>
                                                </div>
                                            ))}
                                        </div>
                                    ) : (
                                        <p className="text-sm text-muted italic">Chưa có task nào.</p>
                                    )}
                                </div>
                            </section>
                        );
                    })}
            </CardContent>
        </Card>
    );
}