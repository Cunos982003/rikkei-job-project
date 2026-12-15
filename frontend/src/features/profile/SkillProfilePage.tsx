import { useState, useCallback, Suspense } from "react";
import { useQuery } from "@tanstack/react-query";
import { useParams } from "react-router-dom";
import { Skeleton } from "@/components/ui/skeleton";
import { Card, CardContent, CardHeader } from "@/components/common/Card";
import { Badge } from "@/components/common/Badge";
import { Progress } from "@/components/ui/progress";
import { Separator } from "@/components/ui/separator";
import { useSkillProfile } from "@/features/profile/hooks";
import type { SkillCompetencyItem, SkillProfileItem } from "@/api/endpoints/profile.api";
import { profileApi } from "@/api/endpoints/profile.api";
import { useAuthStore } from "@/store/useAuthStore";
import { cn } from "@/utils/cn";
import { Award, User, ChevronDown, ChevronUp, Calendar, CheckCircle2, AlertCircle } from "lucide-react";
import { LevelConstants } from "@/common/LevelConstants";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";
import { toast } from "sonner";
import { evidenceApi, type EvidenceReportItem } from "@/api/endpoints/evidence.api";

// IMPORT 2 KHỐI CỦA BẠN VÀO ĐÂY (Kiểm tra lại đường dẫn cho đúng)
import { InternshipBlock } from "./components/InternshipBlock";
import { MentorEvaluationsBlock } from "./components/MentorEvaluations";
import { OverallCompetencyBlock } from "./components/OverallCompetencyBlock";

function SkillProfileContent() {
  const { userId } = useParams<{ userId?: string }>();
  const { user } = useAuthStore();
  const isOwnProfile = !userId;
  const effectiveUserId = userId || user?.id;
  const { data, isLoading, error, refetch } = useSkillProfile(userId);
  const { data: competencyData } = useQuery({
    queryKey: ["competency", userId ?? "me"],
    queryFn: async () => {
      const res = userId
        ? await profileApi.getUserCompetency(userId)
        : await profileApi.getMyCompetency();
      return res.data ?? null;
    },
    staleTime: 30 * 1000,
    retry: false,
  });
  const competencyBySkillId = (competencyData?.skills ?? []).reduce<Record<string, SkillCompetencyItem>>((acc, s) => {
    acc[s.skillId] = s;
    return acc;
  }, {});
  const { data: myReports = [], refetch: refetchMyReports } = useQuery({
    queryKey: ["my-evidence-reports"],
    queryFn: async () => {
      const res = await evidenceApi.getMyEvidenceReports({ page: 0, size: 50 }).catch(() => null);
      return (res?.data?.items ?? []).filter((r) => r.targetType !== "INTERNSHIP");
    },
    enabled: isOwnProfile,
    staleTime: 30 * 1000,
  });

  const loadMyReports = useCallback(async () => {
    await refetchMyReports();
  }, [refetchMyReports]);

  const reportsByEvidenceId = myReports.reduce<Record<string, EvidenceReportItem>>((acc, report) => {
    if (report.evidenceId && !acc[report.evidenceId]) {
      acc[report.evidenceId] = report;
    }
    return acc;
  }, {});

  const skills = data ?? [];
  const groups = groupSkillsByGroup(skills);

  if (isLoading) {
    return (
        <div className="space-y-6">
          <div className="flex items-center justify-between">
            <h1 className="text-2xl font-bold">Hồ sơ kỹ năng</h1>
            <Badge variant="default">Đang tải...</Badge>
          </div>
          <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
            {[...Array(6)].map((_, i) => (
                <Card key={i} className="h-32">
                  <CardContent>
                    <Skeleton className="h-6 w-3/4 mb-4" />
                    <Skeleton className="h-4 w-1/2 mb-2" />
                    <Skeleton className="h-4 w-1/4" />
                  </CardContent>
                </Card>
            ))}
          </div>
        </div>
    );
  }

  if (error) {
    return (
        <div className="text-center py-12">
          <p className="text-red-600 mb-4">Không thể tải hồ sơ kỹ năng</p>
          <button
              onClick={() => refetch()}
              className="px-4 py-2 bg-primary text-primary-foreground rounded-lg hover:bg-primary/90"
          >
            Thử lại
          </button>
        </div>
    );
  }

  return (
      <div className="space-y-6">
        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold">
              {isOwnProfile ? "Hồ sơ kỹ năng của tôi" : "Hồ sơ kỹ năng ứng viên"}
            </h1>
            <p className="text-muted-foreground">
              {skills.length} kỹ năng •
              {skills.filter((s: SkillProfileItem) => s.verifiedScore !== null).length} đã xác thực •
              {skills.filter((s: SkillProfileItem) => isSelfOnly(s)).length} tự khai
            </p>
          </div>
        </div>

        <OverallCompetencyBlock userId={userId} />

        {Object.entries(groups).map(([group, groupSkills]) => (
            <section key={group} className="space-y-4">
              <div className="flex items-center justify-between">
                <h2 className="text-lg font-semibold text-foreground">{group}</h2>
                <Badge variant="outline" className="text-xs">
                  {groupSkills.length} kỹ năng
                </Badge>
              </div>

              <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
                {groupSkills.map((skill) => (
                    <SkillCard
                      key={skill.skillId}
                      skill={skill}
                      competencySkill={competencyBySkillId[skill.skillId]}
                      isOwnProfile={isOwnProfile}
                      reportsByEvidenceId={reportsByEvidenceId}
                      onReportSubmitted={loadMyReports}
                    />
                ))}
              </div>
            </section>
        ))}

        {skills.length === 0 && (
            <div className="text-center py-12">
              <p className="text-muted-foreground mb-4">
                {isOwnProfile
                    ? "Bạn chưa có kỹ năng nào. Hãy cập nhật hồ sơ hoặc chờ đồng bộ từ LMS."
                    : "Ứng viên này chưa có kỹ năng nào."}
              </p>
            </div>
        )}

        {/* ======================================================== */}
        {/* KHU VỰC HIỂN THỊ CÁC KHỐI BẠN VỪA CODE (TT-01 & DG-01) */}
        {/* ======================================================== */}
        <div className="mt-12 pt-8 border-t space-y-6">
          <h2 className="text-xl font-bold">Kinh nghiệm & Đánh giá</h2>

          {/* Khối Thực tập IOC */}
          <InternshipBlock userId={effectiveUserId} />

          {/* Khối Đánh giá từ Mentor */}
          <MentorEvaluationsBlock userId={effectiveUserId} />
        </div>

        {/* Lịch sử báo cáo dữ liệu sai của ứng viên */}
        {isOwnProfile && myReports.length > 0 && (
          <Card className="mt-6">
            <CardHeader>
              <h2 className="text-lg font-semibold text-foreground flex items-center gap-2">
                <AlertCircle className="h-5 w-5 text-primary" />
                Báo cáo dữ liệu sai của tôi ({myReports.length})
              </h2>
            </CardHeader>
            <CardContent className="space-y-3">
              {myReports.map((report) => (
                <div
                  key={report.id}
                  className="p-3 rounded-lg border border-border bg-surface/60 space-y-1.5"
                >
                  <div className="flex items-start justify-between gap-2 flex-wrap">
                    <div>
                      <p className="font-medium text-sm text-foreground">
                        {report.targetLabel || "Bằng chứng kỹ năng"}
                      </p>
                      <p className="text-xs text-muted-foreground">
                        Gửi lúc: {new Date(report.createdAt).toLocaleString("vi-VN")}
                      </p>
                    </div>
                    <Badge
                      variant={
                        report.status === "RESOLVED"
                          ? "verified"
                          : report.status === "REJECTED"
                          ? "danger"
                          : "warning"
                      }
                    >
                      {report.status === "RESOLVED"
                        ? "Đã xử lý"
                        : report.status === "REJECTED"
                        ? "Từ chối"
                        : "Đang chờ xử lý"}
                    </Badge>
                  </div>
                  <p className="text-sm text-foreground">
                    <span className="text-muted-foreground">Nội dung: </span>
                    {report.reason}
                  </p>
                  {report.resolutionNote && (
                    <div className="p-2 rounded bg-slate-50 border border-slate-200 text-sm">
                      <span className="font-medium text-slate-700">Kết quả xử lý từ Admin: </span>
                      <span className="text-slate-600">{report.resolutionNote}</span>
                    </div>
                  )}
                </div>
              ))}
            </CardContent>
          </Card>
        )}

      </div>
  );
}

function SkillCard({
  skill,
  competencySkill,
  isOwnProfile,
  reportsByEvidenceId,
  onReportSubmitted,
}: {
  skill: SkillProfileItem;
  competencySkill?: SkillCompetencyItem;
  isOwnProfile: boolean;
  reportsByEvidenceId: Record<string, EvidenceReportItem>;
  onReportSubmitted: () => Promise<void>;
}) {
  const [showEvidences, setShowEvidences] = useState(false);
  const [reportingEvidence, setReportingEvidence] = useState<typeof skill.evidences[0] | null>(null);
  const [reportContent, setReportContent] = useState("");
  const [reportSubmitting, setReportSubmitting] = useState(false);
  const displayScore = skill.verifiedScore ?? skill.selfScore ?? 0;
  const isSelfOnlySkill = skill.verifiedScore === null && skill.selfScore !== null;
  const levelLabel = getLevelLabel(skill.level);

  const handleReportClick = (evidence: typeof skill.evidences[0]) => {
    setReportingEvidence(evidence);
    setReportContent("");
  };

  const handleSubmitReport = async () => {
    if (!reportingEvidence || !reportContent.trim()) return;

    setReportSubmitting(true);
    try {
      await evidenceApi.createEvidenceReport({
        evidenceId: reportingEvidence.id,
        targetType: "SKILL_EVIDENCE",
        targetLabel: `${skill.skillName} — ${reportingEvidence.title || reportingEvidence.source}`,
        reason: reportContent.trim(),
      });
      toast.success("Đã gửi báo cáo dữ liệu sai");
      setReportingEvidence(null);
      setReportContent("");
      await onReportSubmitted();
    } catch (error: any) {
      const msg = error.response?.data?.message || "Gửi báo cáo thất bại";
      toast.error(msg);
    } finally {
      setReportSubmitting(false);
    }
  };

  return (
      <Card className="overflow-hidden transition-shadow hover:shadow-md h-full">
        <CardHeader className="pb-2">
          <div className="flex items-start justify-between">
            <div className="flex-1 min-w-0">
              <h3 className="font-semibold text-foreground truncate">{skill.skillName}</h3>
              <p className="text-sm text-muted-foreground">{skill.skillCode}</p>
            </div>
            <div className="flex items-center gap-1.5">
              {/* Only show self-declared badge for self-only skills; verified skills don't need badge since section title indicates it */}
              {isSelfOnlySkill && (
                  <Badge variant="self" className="text-xs gap-1">
                    <User className="h-3 w-3" />
                    Tự khai
                  </Badge>
              )}
              <button
                  onClick={() => setShowEvidences(!showEvidences)}
                  className="p-1 hover:bg-accent rounded transition-colors"
                  aria-label={showEvidences ? "Ẩn bằng chứng" : "Hiện bằng chứng"}
              >
                {showEvidences ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
              </button>
            </div>
          </div>
        </CardHeader>

        <CardContent className="space-y-3 pb-3">
          {/* Score and Level grouped together */}
          <div className="flex items-end justify-between gap-2">
            <Progress value={displayScore} className="flex-1 min-w-0" />
            <div className="flex items-center gap-2 whitespace-nowrap flex-shrink-0">
              <span className="text-lg font-bold text-foreground">{displayScore}</span>
              <Badge variant="outline" className="text-xs">
                {levelLabel}
              </Badge>
            </div>
          </div>

          {competencySkill && (competencySkill.contributions.length > 0 || competencySkill.manuallyAdjusted) && (
            <div className="space-y-1.5">
              {competencySkill.manuallyAdjusted && (
                <div className="text-[11px] font-medium text-amber-700 bg-amber-50 border border-amber-200 rounded px-2 py-0.5 inline-block">
                  Đã chỉnh tay{competencySkill.adjustmentReason ? `: ${competencySkill.adjustmentReason}` : ""}
                </div>
              )}
              {competencySkill.contributions.length > 0 && (
                <div className="flex flex-wrap gap-1">
                  {competencySkill.contributions.map((c) => (
                    <span
                      key={c.source}
                      className="text-[11px] bg-slate-50 border border-slate-200 rounded px-1.5 py-0.5 text-slate-700"
                    >
                      {c.source}: {c.score} ({c.effectiveSharePercent}%)
                    </span>
                  ))}
                </div>
              )}
            </div>
          )}

          {skill.evidences.length > 0 && (
              <button
                  onClick={() => setShowEvidences(!showEvidences)}
                  className="text-xs text-primary hover:underline w-full text-left"
              >
                {showEvidences ? "Ẩn bằng chứng" : `${skill.evidences.length} bằng chứng`}
              </button>
          )}

          {showEvidences && skill.evidences.length > 0 && (
              <>
                <Separator />
                <div className="space-y-2 max-h-60 overflow-y-auto">
                  {skill.evidences.map((evidence: typeof skill.evidences[0], index: number) => (
                      <div
                          key={`${evidence.source}-${evidence.title}-${index}`}
                          className="p-3 bg-card border rounded-lg hover:bg-accent/50 transition-colors min-h-[96px]"
                      >
                        <div className="flex items-start justify-between gap-2 mb-2">
                          <div className="flex-1 min-w-0">
                            <h4 className="font-medium text-foreground truncate">{evidence.title}</h4>
                            <p className="text-sm text-muted-foreground">{evidence.source}</p>
                          </div>
                          <div className="flex items-center gap-1.5 flex-wrap">
                            <Badge variant={getSourceVariant(evidence.source)} className="gap-1">
                              {getSourceIcon(evidence.source)}
                              {evidence.source}
                            </Badge>
                            <Badge variant={evidence.verified ? "verified" : "self"} className="gap-1">
                              {evidence.verified ? (
                                  <>
                                    <CheckCircle2 className="h-3 w-3" />
                                    Đã xác thực
                                  </>
                              ) : (
                                  <>
                                    <User className="h-3 w-3" />
                                    Chưa xác thực
                                  </>
                              )}
                            </Badge>
                          </div>
                        </div>

                        <div className="flex items-center justify-between text-sm">
                          <div className="flex items-center gap-2">
                      <span className={cn(
                          "font-semibold px-2 py-0.5 rounded",
                          evidence.score >= 80 && "text-green-700 bg-green-100",
                          evidence.score >= 60 && evidence.score < 80 && "text-yellow-700 bg-yellow-100",
                          evidence.score >= 40 && evidence.score < 60 && "text-orange-700 bg-orange-100",
                          evidence.score < 40 && "text-red-700 bg-red-100"
                      )}>
                        {evidence.score}/100
                      </span>
                            <span className="flex items-center gap-1 text-muted-foreground">
                        <Calendar className="h-3 w-3" />
                              {new Date(evidence.recordedAt).toLocaleDateString("vi-VN")}
                      </span>
                          </div>
                          {isOwnProfile && (
                            <div className="flex items-center gap-1.5">
                              {reportsByEvidenceId[evidence.id] && (
                                <Badge
                                  variant={
                                    reportsByEvidenceId[evidence.id].status === "RESOLVED"
                                      ? "verified"
                                      : reportsByEvidenceId[evidence.id].status === "REJECTED"
                                      ? "danger"
                                      : "warning"
                                  }
                                  className="text-xs"
                                >
                                  {reportsByEvidenceId[evidence.id].status === "RESOLVED"
                                    ? "Đã xử lý"
                                    : reportsByEvidenceId[evidence.id].status === "REJECTED"
                                    ? "Từ chối"
                                    : "Đang chờ"}
                                </Badge>
                              )}
                              <Button
                                variant="outline"
                                size="sm"
                                leftIcon={<AlertCircle className="h-3.5 w-3.5" />}
                                onClick={() => handleReportClick(evidence)}
                                disabled={reportSubmitting || reportsByEvidenceId[evidence.id]?.status === "OPEN"}
                              >
                                Báo dữ liệu sai
                              </Button>
                            </div>
                          )}
                        </div>
                      </div>
                  ))}
                </div>
              </>
          )}

          {/* Report Modal */}
          <Modal
            isOpen={!!reportingEvidence}
            onClose={() => setReportingEvidence(null)}
            title="Báo dữ liệu sai"
            description={`Bằng chứng: ${reportingEvidence?.title}`}
            closeOnOverlayClick={!reportSubmitting}
            footer={
              <>
                <Button variant="outline" onClick={() => setReportingEvidence(null)} disabled={reportSubmitting}>
                  Hủy
                </Button>
                <Button onClick={handleSubmitReport} isLoading={reportSubmitting} disabled={reportSubmitting || !reportContent.trim()}>
                  Gửi báo cáo
                </Button>
              </>
            }
          >
            <div className="space-y-3">
              <p className="text-sm text-muted-foreground">
                Vui lòng mô tả nội dung dữ liệu sai để chúng tôi kiểm tra.
              </p>
              <textarea
                value={reportContent}
                onChange={e => setReportContent(e.target.value)}
                rows={4}
                maxLength={2000}
                placeholder="Ví dụ: Điểm số không đúng, tên khóa học sai, ngày tháng không chính xác..."
                className="w-full rounded-lg border border-border bg-surface p-3 text-sm outline-none focus:border-primary"
              />
              <p className="text-right text-xs text-muted-foreground">{reportContent.length}/2000</p>
            </div>
          </Modal>
        </CardContent>
      </Card>
  );
}

export function SkillProfilePage() {
  return (
      <Suspense fallback={
        <div className="space-y-6">
          <div className="flex items-center justify-between">
            <Skeleton className="h-8 w-48" />
            <Skeleton className="h-6 w-24" />
          </div>
          <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
            {[...Array(6)].map((_, i) => (
                <Card key={i} className="h-32">
                  <CardContent>
                    <Skeleton className="h-6 w-3/4 mb-4" />
                    <Skeleton className="h-4 w-1/2 mb-2" />
                    <Skeleton className="h-4 w-1/4" />
                  </CardContent>
                </Card>
            ))}
          </div>
        </div>
      }>
        <div className="container mx-auto py-6 px-4">
          <SkillProfileContent />
        </div>
      </Suspense>
  );
}

// Helper functions
function groupSkillsByGroup(skills: SkillProfileItem[]): Record<string, SkillProfileItem[]> {
  return skills.reduce((acc, skill) => {
    if (!acc[skill.group]) {
      acc[skill.group] = [];
    }
    acc[skill.group].push(skill);
    return acc;
  }, {} as Record<string, SkillProfileItem[]>);
}

function isSelfOnly(skill: SkillProfileItem): boolean {
  return skill.verifiedScore === null && skill.selfScore !== null;
}

function getLevelLabel(level: string): string {
  const levelMap: Record<string, string> = {
    'VUNG': LevelConstants.LEVEL_VUNG,
    'KHA': LevelConstants.LEVEL_KHA,
    'NANG_CAO': LevelConstants.LEVEL_NANG_CAO,
    'CO_BAN': LevelConstants.LEVEL_CO_BAN,
  };
  return levelMap[level] || level;
}

function getSourceVariant(source: string): "default" | "primary" | "warning" | "danger" | "outline" | "verified" | "self" {
  const variants: Record<string, "default" | "primary" | "warning" | "danger" | "outline" | "verified" | "self"> = {
    LMS: "default",
    EXAM: "default",
    PM: "primary",
    INTERNSHIP: "primary",
    MENTOR: "outline",
    SELF: "self",
  };
  return variants[source] || "outline";
}

function getSourceIcon(source: string) {
  const icons: Record<string, React.ReactNode> = {
    LMS: <Award className="h-3 w-3" />,
    EXAM: <Award className="h-3 w-3" />,
    PM: <Award className="h-3 w-3" />,
    INTERNSHIP: <User className="h-3 w-3" />,
    MENTOR: <User className="h-3 w-3" />,
    SELF: <User className="h-3 w-3" />,
  };
  return icons[source] || <User className="h-3 w-3" />;
}