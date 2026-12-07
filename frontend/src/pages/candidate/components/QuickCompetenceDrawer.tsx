import React, { useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import {
  X,
  ClipboardCheck,
  CheckCircle2,
  AlertTriangle,
  GraduationCap,
  ExternalLink,
  Send,
  Loader2,
  TrendingUp,
  LogIn,
  Compass,
} from "lucide-react";
import { learningApi, type GapAnalysisResult } from "../../../api/endpoints/learning.api";
import { profileApi, type SkillProfileItem } from "../../../api/endpoints/profile.api";
import { candidateKeys } from "../../../api/queryKeys";
import { useAuthStore } from "../../../store/useAuthStore";
import { Button } from "../../../components/common/Button";
import { Badge } from "../../../components/common/Badge";
import { cn } from "../../../utils/cn";
import { toCanonicalSkillCode } from "../../../utils/skillUtils";

interface DrawerJobSkill {
  skillId?: string;
  skillCode?: string;
  skillName: string;
  minScore?: number;
  isMandatory?: boolean;
  required?: boolean;
}

interface QuickCompetenceDrawerProps {
  isOpen: boolean;
  onClose: () => void;
  jobId: string;
  jobTitle: string;
  companyName: string;
  jobSkills?: DrawerJobSkill[];
  requiredSkills?: string[];
  onOpenApply?: () => void;
  isApplied?: boolean;
}

function normalizeSkillKey(value?: string | null): string {
  if (!value) return "";
  return value.toLowerCase().replace(/[^a-z0-9]/g, "");
}

export const QuickCompetenceDrawer: React.FC<QuickCompetenceDrawerProps> = ({
  isOpen,
  onClose,
  jobId,
  jobTitle,
  companyName,
  jobSkills,
  requiredSkills,
  onOpenApply,
  isApplied,
}) => {
  const { user } = useAuthStore();
  const isCandidate = user?.role === "CANDIDATE";

  // Lấy kết quả phân tích gap thực tế từ learning-service (DT-01)
  const { data: gapRes, isLoading } = useQuery({
    queryKey: candidateKeys.learning.quickGap(jobId),
    queryFn: () => learningApi.getGapAnalysis(jobId).catch(() => null),
    enabled: isOpen && Boolean(jobId) && isCandidate,
    staleTime: 60 * 1000,
    retry: false,
  });

  // Lấy danh sách kỹ năng thực tế của ứng viên từ profile-service (HS-01) làm fallback khi learning-service tạm gián đoạn
  const { data: mySkillsRes } = useQuery({
    queryKey: candidateKeys.skills.byUser(user?.id),
    queryFn: async () => {
      try {
        return await profileApi.getMySkills();
      } catch {
        return null;
      }
    },
    enabled: isOpen && Boolean(user?.id) && isCandidate,
    staleTime: 5 * 60 * 1000,
  });

  // Lấy gợi ý khóa học thực tế từ DT-02
  const { data: courseSuggestionsRes } = useQuery({
    queryKey: candidateKeys.learning.courseSuggestions(),
    queryFn: () => learningApi.getCourseSuggestions().catch(() => null),
    enabled: isOpen && isCandidate,
    staleTime: 60 * 1000,
    retry: false,
  });

  const candidateSkillsMap = useMemo(() => {
    const map = new Map<string, number>();
    const skills: SkillProfileItem[] = mySkillsRes?.data || [];
    for (const s of skills) {
      // Tuyệt đối chỉ dùng verifiedScore (DT-01), không dùng selfScore
      const score = s.verifiedScore ?? 0;
      const canonical = toCanonicalSkillCode(s.skillName, s.skillCode || s.skillId);
      const keys = [
        canonical.toLowerCase(),
        normalizeSkillKey(s.skillCode),
        normalizeSkillKey(s.skillId),
        normalizeSkillKey(s.skillName),
      ];
      for (const k of keys) {
        if (k) {
          map.set(k, Math.max(map.get(k) ?? 0, score));
        }
      }
    }
    return map;
  }, [mySkillsRes]);

  // Fallback phân tích năng lực tại client dựa trên verifiedScore và đúng công thức DT-01
  const fallbackAnalysis: GapAnalysisResult = useMemo(() => {
    const rawSkills: DrawerJobSkill[] =
      jobSkills && jobSkills.length > 0
        ? jobSkills
        : (requiredSkills || [])
            .filter((s) => Boolean(s && s.trim()))
            .map((s) => ({
              skillId: toCanonicalSkillCode(s),
              skillCode: toCanonicalSkillCode(s),
              skillName: s.trim(),
              minScore: 70,
              isMandatory: true,
            }));

    const allSkills = rawSkills.map((s) => {
      const required = s.minScore ?? 70;
      const isMandatory = s.isMandatory ?? s.required ?? true;
      const canonical = toCanonicalSkillCode(s.skillName, s.skillCode || s.skillId);

      // Chỉ khớp chính xác theo canonical code, skillCode, skillId hoặc tên chuẩn hóa (không dùng substring includes)
      const lookupKeys = [
        canonical.toLowerCase(),
        normalizeSkillKey(s.skillCode),
        normalizeSkillKey(s.skillId),
        normalizeSkillKey(s.skillName),
      ];

      let current = 0;
      for (const k of lookupKeys) {
        if (k && candidateSkillsMap.has(k)) {
          current = candidateSkillsMap.get(k)!;
          break;
        }
      }

      const gap = Math.max(0, required - current);
      const priority: "HIGH" | "MEDIUM" | "LOW" =
        isMandatory && gap > 20 ? "HIGH" : gap > 10 ? "MEDIUM" : "LOW";

      return {
        skillId: canonical || s.skillId || s.skillName,
        skill: s.skillName,
        skillName: s.skillName,
        required,
        current,
        gap,
        priority,
        isMandatory,
      };
    });

    const missingItems = allSkills
      .filter((i) => i.gap > 0)
      .sort((a, b) => b.gap - a.gap);
    const passedCount = allSkills.filter((i) => i.gap <= 0).length;
    const readiness =
      allSkills.length > 0 ? Math.round((passedCount / allSkills.length) * 1000) / 10 : 0;

    return {
      target: {
        type: "JOB",
        id: jobId,
        code: jobId,
        name: jobTitle,
        description: companyName,
      },
      readiness,
      totalRequiredSkills: allSkills.length,
      passedSkillsCount: passedCount,
      missingSkillsCount: missingItems.length,
      computedAt: "",
      items: missingItems,
      allSkills,
    };
  }, [jobSkills, requiredSkills, jobId, jobTitle, companyName, candidateSkillsMap]);

  const analysis: GapAnalysisResult = gapRes?.data || fallbackAnalysis;
  const readiness = analysis?.readiness ?? 0;

  // Phân chia kỹ năng đạt vs còn thiếu (ưu tiên allSkills vì items từ learning-service chỉ chứa kỹ năng thiếu)
  const allItems = useMemo(
    () =>
      analysis?.allSkills && analysis.allSkills.length > 0
        ? analysis.allSkills
        : (analysis?.items ?? []),
    [analysis]
  );
  const passedItems = useMemo(() => allItems.filter((item) => item.gap <= 0), [allItems]);
  const missingItems = useMemo(() => allItems.filter((item) => item.gap > 0), [allItems]);
  const totalCount = analysis?.totalRequiredSkills ?? allItems.length;
  const passedCount = analysis?.passedSkillsCount ?? passedItems.length;
  const missingCount = analysis?.missingSkillsCount ?? missingItems.length;

  // Lọc gợi ý khóa học thực tế từ DT-02 theo các kỹ năng còn thiếu của JD
  const matchedCourseSuggestions = useMemo(() => {
    const suggestions = courseSuggestionsRes?.data;
    if (!Array.isArray(suggestions) || missingItems.length === 0) return [];

    const missingKeys = new Set<string>();
    for (const item of missingItems) {
      if (item.skillId) missingKeys.add(normalizeSkillKey(item.skillId));
      if (item.skillName) missingKeys.add(normalizeSkillKey(item.skillName));
      missingKeys.add(toCanonicalSkillCode(item.skillName, item.skillId).toLowerCase());
    }

    return suggestions
      .filter((sg) => {
        const sIdKey = normalizeSkillKey(sg.skillId);
        const sNameKey = normalizeSkillKey(sg.skillName);
        const sCanonical = toCanonicalSkillCode(sg.skillName, sg.skillId).toLowerCase();
        return (
          (sIdKey && missingKeys.has(sIdKey)) ||
          (sNameKey && missingKeys.has(sNameKey)) ||
          missingKeys.has(sCanonical)
        );
      })
      .slice(0, 3);
  }, [courseSuggestionsRes, missingItems]);

  if (!isOpen) return null;

  const getReadinessLevel = (score: number, hasSkills: boolean) => {
    if (!hasSkills) return { label: "Chưa có dữ liệu kỹ năng", color: "text-slate-600 bg-slate-100 border-slate-200" };
    if (score >= 80) return { label: "Rất phù hợp", color: "text-emerald-600 bg-emerald-50 border-emerald-200" };
    if (score >= 60) return { label: "Khá phù hợp", color: "text-blue-600 bg-blue-50 border-blue-200" };
    return { label: "Cần bổ sung kỹ năng", color: "text-amber-600 bg-amber-50 border-amber-200" };
  };

  const readinessInfo = getReadinessLevel(readiness, totalCount > 0);
  const learningGapUrl = `/candidate/learning?jobId=${encodeURIComponent(jobId)}&tab=gap`;

  return (
    <div className="fixed inset-0 z-50 overflow-hidden">
      {/* 1. Backdrop */}
      <div
        className="fixed inset-0 bg-slate-900/50 backdrop-blur-xs transition-opacity duration-300"
        onClick={onClose}
      />

      {/* 2. Slide Drawer Panel */}
      <div className="fixed inset-y-0 right-0 max-w-full flex pl-10">
        <div className="w-screen max-w-md sm:max-w-lg bg-surface border-l border-border shadow-2xl flex flex-col z-10 animate-in slide-in-from-right duration-300">
          {/* Header */}
          <div className="p-4 sm:p-5 border-b border-border flex items-center justify-between bg-slate-50/70">
            <div className="flex items-center gap-2.5">
              <div className="w-8 h-8 rounded-xl bg-primary text-white flex items-center justify-center shadow-xs">
                <ClipboardCheck className="h-4 w-4" />
              </div>
              <div>
                <h2 className="text-sm font-bold text-foreground">
                  Phân tích Năng lực Nhanh
                </h2>
                <p className="text-[11px] text-muted line-clamp-1 max-w-[280px]">
                  {jobTitle} · {companyName}
                </p>
              </div>
            </div>

            <button
              type="button"
              onClick={onClose}
              aria-label="Đóng bảng phân tích"
              className="p-1.5 text-muted hover:text-foreground rounded-lg transition-colors cursor-pointer"
            >
              <X className="h-5 w-5" />
            </button>
          </div>

          {/* Body Content */}
          <div className="flex-1 overflow-y-auto p-4 sm:p-6 space-y-6">
            {!user || !isCandidate ? (
              <div className="py-12 px-4 text-center space-y-4">
                <div className="w-12 h-12 rounded-2xl bg-primary-light text-primary mx-auto flex items-center justify-center">
                  <LogIn className="h-6 w-6" />
                </div>
                <div className="space-y-1.5">
                  <h3 className="text-sm font-bold text-foreground">
                    Đăng nhập tài khoản Ứng viên để phân tích
                  </h3>
                  <p className="text-xs text-muted leading-relaxed">
                    Hệ thống sẽ đối chiếu kỹ năng đã xác thực trên hồ sơ của bạn với yêu cầu của JD này để tính mức độ sẵn sàng và gợi ý lộ trình bổ sung.
                  </p>
                </div>
                <Link
                  to="/login"
                  onClick={onClose}
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-primary text-white text-xs font-semibold hover:bg-primary/90 transition-colors"
                >
                  <LogIn className="h-3.5 w-3.5" />
                  <span>Đăng nhập ngay</span>
                </Link>
              </div>
            ) : isLoading ? (
              <div className="py-20 flex flex-col items-center justify-center space-y-3 text-muted">
                <Loader2 className="h-8 w-8 animate-spin text-primary" />
                <p className="text-xs">Đang đối chiếu năng lực với yêu cầu JD...</p>
              </div>
            ) : totalCount === 0 ? (
              <div className="py-12 text-center space-y-3">
                <AlertTriangle className="h-8 w-8 text-amber-500 mx-auto" />
                <p className="text-xs font-semibold text-foreground">
                  JD này chưa khai báo danh sách kỹ năng yêu cầu.
                </p>
                <p className="text-[11px] text-muted">
                  Chưa thể tính mức độ sẵn sàng kỹ năng cho tin tuyển dụng này.
                </p>
              </div>
            ) : (
              <>
                {/* Score Banner */}
                <div className="bg-gradient-to-br from-slate-900 to-indigo-950 rounded-2xl p-5 text-white shadow-md relative overflow-hidden">
                  <div className="relative z-10 flex items-center justify-between gap-4">
                    <div>
                      <span className="text-[11px] font-semibold text-emerald-400 uppercase tracking-wider">
                        Mức độ sẵn sàng kỹ năng (DT-01)
                      </span>
                      <div className="flex items-baseline gap-2 mt-1">
                        <span className="text-4xl font-extrabold tracking-tight">
                          {readiness}%
                        </span>
                        <span className="text-xs text-slate-300">sẵn sàng</span>
                      </div>
                      <p className="text-[11px] text-slate-300 mt-1">
                        Tỷ lệ kỹ năng đạt chuẩn yêu cầu (verified)
                      </p>
                      <div className="mt-2">
                        <span
                          className={cn(
                            "inline-block px-2.5 py-0.5 rounded-full text-[11px] font-semibold border",
                            readinessInfo.color
                          )}
                        >
                          {readinessInfo.label}
                        </span>
                      </div>
                    </div>

                    <div className="w-16 h-16 rounded-full border-4 border-emerald-400/30 flex items-center justify-center bg-white/5 backdrop-blur-xs">
                      <TrendingUp className="h-7 w-7 text-emerald-400" />
                    </div>
                  </div>

                  <p className="text-[11px] text-slate-300/90 mt-3 pt-3 border-t border-white/10 leading-relaxed">
                    Tính theo phần trăm kỹ năng đã đạt mức yêu cầu dựa trên điểm xác thực từ hệ thống HS-01 (không tính điểm tự khai).
                  </p>
                </div>

                {/* Stat row */}
                <div className="grid grid-cols-2 gap-3">
                  <div className="p-3 rounded-xl bg-emerald-50/70 border border-emerald-200/80 space-y-1">
                    <div className="flex items-center gap-1.5 text-emerald-800 text-xs font-semibold">
                      <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" />
                      <span>Kỹ năng đã đạt</span>
                    </div>
                    <p className="text-xl font-extrabold text-emerald-900">
                      {passedCount}
                      <span className="text-xs font-normal text-emerald-700 ml-1">
                        / {totalCount}
                      </span>
                    </p>
                  </div>

                  <div className="p-3 rounded-xl bg-amber-50/70 border border-amber-200/80 space-y-1">
                    <div className="flex items-center gap-1.5 text-amber-800 text-xs font-semibold">
                      <AlertTriangle className="h-3.5 w-3.5 text-amber-600" />
                      <span>Cần bổ sung</span>
                    </div>
                    <p className="text-xl font-extrabold text-amber-900">
                      {missingCount}
                      <span className="text-xs font-normal text-amber-700 ml-1">kỹ năng</span>
                    </p>
                  </div>
                </div>

                {/* 1. Kỹ năng đạt yêu cầu */}
                <div className="space-y-2.5">
                  <h3 className="text-xs font-bold text-foreground uppercase tracking-wider flex items-center gap-1.5">
                    <CheckCircle2 className="h-4 w-4 text-emerald-600" />
                    <span>Kỹ năng đạt yêu cầu ({passedItems.length})</span>
                  </h3>

                  {passedItems.length === 0 ? (
                    <p className="text-xs text-muted italic">Chưa có kỹ năng nào đạt yêu cầu tối thiểu của JD.</p>
                  ) : (
                    <div className="space-y-2">
                      {passedItems.map((item) => (
                        <div
                          key={item.skillId}
                          className="p-3 rounded-xl border border-emerald-200/70 bg-emerald-50/30 flex items-center justify-between text-xs"
                        >
                          <div>
                            <span className="font-semibold text-foreground">
                              {item.skillName || item.skill}
                            </span>
                            {item.isMandatory && (
                              <span className="ml-1.5 text-[10px] text-danger font-medium">
                                *Bắt buộc
                              </span>
                            )}
                          </div>
                          <div className="flex items-center gap-2">
                            <span className="text-slate-500">
                              Điểm: <strong className="text-emerald-700">{item.current}</strong> / {item.required}
                            </span>
                            <Badge variant="verified" size="sm">
                              Đạt chuẩn
                            </Badge>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>

                {/* 2. Khoảng thiếu hụt cần cải thiện */}
                {missingItems.length > 0 && (
                  <div className="space-y-2.5">
                    <h3 className="text-xs font-bold text-foreground uppercase tracking-wider flex items-center gap-1.5">
                      <AlertTriangle className="h-4 w-4 text-amber-600" />
                      <span>Khoảng thiếu hụt cần bù đắp ({missingItems.length})</span>
                    </h3>

                    <div className="space-y-2">
                      {missingItems.map((item) => (
                        <div
                          key={item.skillId}
                          className="p-3 rounded-xl border border-amber-200/80 bg-amber-50/30 space-y-1.5 text-xs"
                        >
                          <div className="flex items-center justify-between">
                            <div className="flex items-center gap-1.5">
                              <span className="font-semibold text-foreground">
                                {item.skillName || item.skill}
                              </span>
                              <span
                                className={cn(
                                  "text-[10px] font-bold px-1.5 py-0.5 rounded",
                                  item.priority === "HIGH"
                                    ? "bg-rose-100 text-rose-700"
                                    : item.priority === "MEDIUM"
                                      ? "bg-amber-100 text-amber-700"
                                      : "bg-slate-100 text-slate-600"
                                )}
                              >
                                {item.priority}
                              </span>
                            </div>
                            <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-amber-100 text-amber-800">
                              Thiếu {item.gap} điểm
                            </span>
                          </div>

                          <div className="flex items-center justify-between text-muted text-[11px]">
                            <span>Hiện tại: {item.current} điểm</span>
                            <span>Yêu cầu JD: {item.required} điểm</span>
                          </div>

                          {/* Progress bar so sánh */}
                          <div className="w-full bg-slate-200 rounded-full h-1.5 overflow-hidden">
                            <div
                              className="bg-amber-500 h-1.5 rounded-full"
                              style={{ width: `${Math.min(100, Math.round((item.current / (item.required || 1)) * 100))}%` }}
                            />
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                )}

                {/* 3. Gợi ý khóa học & Lộ trình chi tiết (DT-01 / DT-02 / DT-03) */}
                <div className="space-y-2.5">
                  <h3 className="text-xs font-bold text-foreground uppercase tracking-wider flex items-center gap-1.5">
                    <GraduationCap className="h-4 w-4 text-primary" />
                    <span>Khóa học gợi ý & Lộ trình bổ sung</span>
                  </h3>

                  {matchedCourseSuggestions.length > 0 ? (
                    <div className="space-y-2">
                      {matchedCourseSuggestions.map((sg) => {
                        const firstCourse = sg.courses?.[0];
                        return (
                          <div
                            key={sg.skillId}
                            className="p-3 rounded-xl border border-border bg-slate-50 space-y-1.5 text-xs"
                          >
                            <div className="flex items-start justify-between gap-2">
                              <div>
                                <p className="font-bold text-foreground">
                                  {firstCourse ? firstCourse.courseName : `Bổ sung ${sg.skillName}`}
                                </p>
                                <p className="text-[11px] text-muted mt-0.5">
                                  Kỹ năng: {sg.skillName} · Thiếu {sg.gap} điểm
                                  {firstCourse?.lessonHint ? ` · ${firstCourse.lessonHint}` : ""}
                                </p>
                              </div>
                              <span className="text-[10px] font-bold px-2 py-0.5 rounded bg-blue-100 text-blue-800 shrink-0">
                                LMS
                              </span>
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  ) : (
                    <p className="text-xs text-muted leading-relaxed">
                      {missingItems.length > 0
                        ? "Xem bảng phân tích thiếu hụt chi tiết và danh sách khóa học LMS phù hợp cho từng kỹ năng còn thiếu."
                        : "Bạn đã đạt đủ kỹ năng yêu cầu cho vị trí này. Bạn có thể xem thêm bảng phân tích chi tiết theo lộ trình cá nhân."}
                    </p>
                  )}

                  <Link
                    to={learningGapUrl}
                    onClick={onClose}
                    className="w-full inline-flex items-center justify-center gap-1.5 px-3.5 py-2.5 rounded-xl border border-primary/30 bg-primary-light/60 text-primary text-xs font-semibold hover:bg-primary-light transition-colors"
                  >
                    <Compass className="h-3.5 w-3.5" />
                    <span>Xem lộ trình & phân tích chi tiết</span>
                    <ExternalLink className="h-3 w-3" />
                  </Link>
                </div>
              </>
            )}
          </div>

          {/* Footer Action */}
          <div className="p-4 border-t border-border bg-surface flex items-center justify-between gap-3">
            <Button variant="outline" size="sm" onClick={onClose}>
              Đóng
            </Button>

            {onOpenApply && (
              isApplied ? (
                <div className="inline-flex items-center gap-1 text-xs font-medium text-emerald-700 bg-emerald-50 px-3 py-1.5 rounded-lg border border-emerald-200">
                  <CheckCircle2 className="h-4 w-4" />
                  Đã nộp đơn cho vị trí này
                </div>
              ) : (
                <Button
                  variant="primary"
                  size="sm"
                  onClick={() => {
                    onClose();
                    onOpenApply();
                  }}
                  leftIcon={<Send className="h-3.5 w-3.5" />}
                  className="shadow-xs"
                >
                  Nộp đơn ứng tuyển ngay
                </Button>
              )
            )}
          </div>
        </div>
      </div>
    </div>
  );
};

