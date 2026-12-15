import { useState } from "react";
import {
    Card,
    CardContent,
    CardHeader,
    CardTitle,
} from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { Separator } from "@/components/ui/separator";
import { Modal } from "@/components/common/Modal";
import { Button } from "@/components/common/Button";
import {
    AlertCircle,
    CalendarDays,
    CheckCircle2,
    Flag,
    FolderKanban,
    GraduationCap,
    History,
    RefreshCw,
    UserRound,
    ShieldCheck,
} from "lucide-react";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { candidateKeys } from "@/api/queryKeys";
import { evidenceApi, type EvidenceReportItem } from "@/api/endpoints/evidence.api";
import { InternHeaderBanner } from "@/components/hr/InternHeaderBanner";
import { useInternships } from "../hooks/useInternships";
import { useAuthStore } from "@/store/useAuthStore";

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
    mentorEmail?: string;
    mentor_email?: string;
    startDate?: string | null;
    start_date?: string | null;
    endDate?: string | null;
    end_date?: string | null;
    finalScore?: number | null;
    final_score?: number | null;
    tasks?: RawInternshipTask[];
}

interface InternshipBlockProps {
    userId?: string;
    internName?: string;
    itemsOverride?: unknown[];
    readOnly?: boolean;
    hideOnError?: boolean;
}

function formatDate(value?: string | null): string {
    if (!value) return "Chưa cập nhật";
    const parsed = new Date(value);
    if (Number.isNaN(parsed.getTime())) return value;
    return parsed.toLocaleDateString("vi-VN");
}

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const REPORT_STATUS_STYLE: Record<string, { label: string; className: string }> = {
    OPEN: { label: "Chờ xử lý", className: "bg-amber-50 text-amber-700 border-amber-200" },
    RESOLVED: { label: "Đã xử lý", className: "bg-emerald-50 text-emerald-700 border-emerald-200" },
    REJECTED: { label: "Từ chối", className: "bg-rose-50 text-rose-700 border-rose-200" },
};

export function InternshipBlock({
    userId,
    internName,
    itemsOverride,
    readOnly = false,
    hideOnError = false,
}: InternshipBlockProps) {
    const queryClient = useQueryClient();
    const authUser = useAuthStore((s) => s.user);
    const effectiveUserId = userId || authUser?.id;
    const displayName = internName || authUser?.fullName || authUser?.email || "Ứng viên";
    const [reportModalItem, setReportModalItem] = useState<{ id: string; label: string } | null>(null);
    const [reportReason, setReportReason] = useState("");
    const [showMyReports, setShowMyReports] = useState(false);

    const { data: queryData, isLoading: queryLoading, isError: queryError, refetch, isFetching } = useInternships(
        itemsOverride ? undefined : userId,
        { enabled: !itemsOverride, silentError: readOnly || hideOnError }
    );
    const myReportsQuery = useQuery({
        queryKey: ["my-evidence-reports", "INTERNSHIP"],
        queryFn: async () => {
            const res = await evidenceApi.getMyEvidenceReports({ page: 0, size: 20 });
            return {
                ...res,
                data: res.data
                    ? { ...res.data, items: (res.data.items ?? []).filter((r) => r.targetType === "INTERNSHIP") }
                    : res.data,
            };
        },
        enabled: !readOnly && !itemsOverride && Boolean(authUser?.id),
    });

    const createReportMutation = useMutation({
        mutationFn: async () => {
            if (!reportModalItem) return;
            const trimmed = reportReason.trim();
            if (!trimmed) throw new Error("Vui lòng nhập nội dung báo sai / khiếu nại");
            return evidenceApi.createEvidenceReport({
                evidenceId: reportModalItem.id,
                targetType: "INTERNSHIP",
                targetLabel: reportModalItem.label,
                reason: trimmed,
            });
        },
        onSuccess: () => {
            toast.success("Đã gửi báo sai / khiếu nại tới Admin");
            setReportModalItem(null);
            setReportReason("");
            setShowMyReports(true);
            void queryClient.invalidateQueries({ queryKey: ["my-evidence-reports", "INTERNSHIP"] });
        },
        onError: (err: unknown) => {
            const msg = err instanceof Error ? err.message : "Không thể gửi báo sai lúc này";
            toast.error(msg);
        },
    });
    const data = itemsOverride ?? queryData;
    const isLoading = itemsOverride ? false : queryLoading;
    const isError = itemsOverride ? false : queryError;

    if (hideOnError && isError) {
        return null;
    }

    const handleRefresh = async () => {
        await refetch();
        await Promise.all([
            queryClient.invalidateQueries({ queryKey: ["mySkills"] }),
            queryClient.invalidateQueries({ queryKey: ["myPortfolio"] }),
            queryClient.invalidateQueries({ queryKey: candidateKeys.skills.byUser(effectiveUserId) }),
            queryClient.invalidateQueries({ queryKey: candidateKeys.profile.portfolio(effectiveUserId) }),
            queryClient.invalidateQueries({ queryKey: candidateKeys.profile.cvs.all() }),
        ]);
    };
    const internships = ((data ?? []) as unknown as RawInternshipItem[]).map((raw, idx) => ({
        id: raw.id || String(idx),
        internName: raw.internName || displayName,
        batchName: raw.batchName ?? raw.batch_name ?? "Đợt thực tập IOC",
        topicName: raw.topicName ?? raw.topic_name ?? "Chưa cập nhật đề tài",
        groupName: raw.groupName ?? raw.group_name ?? "Chưa cập nhật nhóm",
        mentorEmail: raw.mentorEmail ?? raw.mentor_email ?? "Chưa cập nhật",
        startDate: formatDate(raw.startDate ?? raw.start_date),
        endDate: formatDate(raw.endDate ?? raw.end_date),
        finalScore: raw.finalScore ?? raw.final_score ?? null,
        tasks: (raw.tasks ?? []).map((t, tIdx) => ({
            id: t.id || `${idx}-${tIdx}`,
            title: t.title || "Task nghiệm thu",
            acceptedScore: t.acceptedScore ?? t.accepted_score ?? null,
            acceptedAt: t.acceptedAt ?? t.accepted_at ?? null,
        })),
    }));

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

                {!isLoading && !isError && internships.length === 0 && (
                    <div className="rounded-xl border border-dashed p-8 text-center">
                        <GraduationCap className="mx-auto h-10 w-10 text-muted-foreground" />
                        <p className="mt-3 font-medium">Chưa có dữ liệu thực tập IOC</p>
                    </div>
                )}

                {!isLoading &&
                    !isError &&
                    internships.map((item) => {
                        const acceptedTasks = item.tasks ?? [];

                        return (
                            <section
                                key={item.id}
                                className="space-y-5 rounded-xl border border-border-subtle p-4 sm:p-6 bg-slate-50/50"
                            >
                                {/* Banner thực tập */}
                                <div className="w-full">
                                    <InternHeaderBanner
                                        internName={item.internName}
                                        batchName={item.batchName}
                                        mentorEmail={item.mentorEmail}
                                        finalScore={item.finalScore}
                                    />
                                </div>

                                {/* THÔNG TIN CHI TIẾT */}
                                <div className="grid gap-4 text-sm sm:grid-cols-2 pt-2">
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

                                {!readOnly && UUID_REGEX.test(item.id) && (
                                    <div className="flex justify-end pt-1">
                                        <button
                                            type="button"
                                            onClick={() => {
                                                setReportModalItem({
                                                    id: item.id,
                                                    label: `${item.batchName} — ${item.topicName}`,
                                                });
                                                setReportReason("");
                                            }}
                                            className="inline-flex items-center gap-1.5 rounded-lg border border-border-subtle bg-surface px-3 py-1.5 text-xs font-medium text-muted hover:text-primary hover:border-primary-border transition-colors"
                                        >
                                            <Flag className="h-3.5 w-3.5" />
                                            Báo sai / Khiếu nại
                                        </button>
                                    </div>
                                )}
                            </section>
                        );
                    })}

                {!readOnly && !itemsOverride && (
                    <div className="pt-2">
                        <button
                            type="button"
                            onClick={() => setShowMyReports((v) => !v)}
                            className="inline-flex items-center gap-2 text-xs font-semibold text-muted hover:text-foreground transition-colors"
                        >
                            <History className="h-4 w-4 text-primary" />
                            <span>
                                Lịch sử báo sai của tôi ({myReportsQuery.data?.data?.items?.length ?? 0})
                            </span>
                        </button>

                        {showMyReports && (
                            <div className="mt-3 space-y-2 rounded-xl border border-border-subtle bg-slate-50/50 p-4">
                                {(myReportsQuery.data?.data?.items ?? []).length === 0 ? (
                                    <p className="text-xs text-muted">Bạn chưa gửi báo sai / khiếu nại nào.</p>
                                ) : (
                                    (myReportsQuery.data?.data?.items ?? []).map((rep: EvidenceReportItem) => {
                                        const st = REPORT_STATUS_STYLE[rep.status] ?? {
                                            label: rep.status,
                                            className: "bg-slate-100 text-slate-700 border-slate-200",
                                        };
                                        return (
                                            <div
                                                key={rep.id}
                                                className="rounded-lg border border-border-subtle bg-surface p-3 space-y-1.5 text-xs"
                                            >
                                                <div className="flex items-center justify-between gap-2 flex-wrap">
                                                    <span className="font-semibold text-foreground">
                                                        {rep.targetLabel || (rep.targetType === "INTERNSHIP" ? "Thực tập IOC" : "Bằng chứng kỹ năng")}
                                                    </span>
                                                    <Badge variant="outline" className={st.className}>
                                                        {st.label}
                                                    </Badge>
                                                </div>
                                                <p className="text-foreground">{rep.reason}</p>
                                                {rep.resolutionNote && (
                                                    <p className="flex items-start gap-1.5 rounded bg-slate-50 p-2 text-muted">
                                                        <AlertCircle className="h-3.5 w-3.5 mt-0.5 shrink-0 text-primary" />
                                                        <span>Phản hồi Admin: {rep.resolutionNote}</span>
                                                    </p>
                                                )}
                                                <p className="text-[11px] text-muted">
                                                    Gửi lúc: {new Date(rep.createdAt).toLocaleString("vi-VN")}
                                                </p>
                                            </div>
                                        );
                                    })
                                )}
                            </div>
                        )}
                    </div>
                )}
            </CardContent>

            <Modal
                isOpen={Boolean(reportModalItem)}
                onClose={() => setReportModalItem(null)}
                title="Báo sai / Khiếu nại dữ liệu thực tập IOC"
                size="md"
            >
                <div className="space-y-4">
                    {reportModalItem && (
                        <div className="rounded-lg border border-border-subtle bg-slate-50 p-3 text-xs text-foreground">
                            Đối tượng: <span className="font-semibold">{reportModalItem.label}</span>
                        </div>
                    )}
                    <div>
                        <label className="mb-1.5 block text-xs font-semibold text-foreground">
                            Nội dung sai sót / khiếu nại <span className="text-rose-500">*</span>
                        </label>
                        <textarea
                            rows={4}
                            value={reportReason}
                            onChange={(e) => setReportReason(e.target.value)}
                            placeholder="Mô tả chi tiết thông tin sai lệch (điểm, số task nghiệm thu, đề tài, mentor...) để Admin đối chiếu và đồng bộ lại..."
                            className="w-full rounded-lg border border-border bg-surface p-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
                        />
                    </div>
                    <div className="flex justify-end gap-2">
                        <Button variant="outline" onClick={() => setReportModalItem(null)}>
                            Hủy
                        </Button>
                        <Button
                            variant="primary"
                            isLoading={createReportMutation.isPending}
                            disabled={!reportReason.trim()}
                            onClick={() => createReportMutation.mutate()}
                        >
                            Gửi báo sai
                        </Button>
                    </div>
                </div>
            </Modal>
        </Card>
    );
}