import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { isAxiosError } from "axios";
import { Card, CardContent } from "@/components/ui/card";
import { Separator } from "@/components/ui/separator";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState } from "@/components/feedback/EmptyState";
import { ListErrorState } from "@/components/feedback/ListErrorState";
import { ClipboardCheck, ArrowRight, Save, RotateCcw, AlertCircle } from "lucide-react";
import { toast } from "sonner";
import { candidateKeys } from "@/api/queryKeys";
import { useSmartBack } from "@/hooks/useSmartBack";
import {
  selfAssessmentApi,
  type SelfAssessmentTemplate,
} from "@/api/endpoints/self-assessment.api";
import type { ApiErrorDetail, ApiResponse } from "@/api/types/api";

function extractErrorMessage(error: unknown, fallback: string): string {
  if (isAxiosError<ApiResponse<ApiErrorDetail>>(error)) {
    const apiMessage = error.response?.data?.message;
    if (apiMessage && apiMessage.trim().length > 0) {
      return apiMessage;
    }
    if (error.response?.status === 409) {
      return "Bạn chỉ được gửi tự đánh giá tối đa 1 lần mỗi 7 ngày.";
    }
    if (error.response?.status === 429) {
      return "Bạn đã gửi quá nhiều lần trong 7 ngày, vui lòng thử lại sau.";
    }
  }
  return fallback;
}

export default function SelfAssessmentPage() {
  const navigate = useNavigate();
  const handleBack = useSmartBack("/candidate/profile");
  const queryClient = useQueryClient();
  const [scores, setScores] = useState<Record<string, number>>({});
  const [notes, setNotes] = useState<Record<string, string>>({});
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const {
    data: template,
    isLoading,
    isError,
    refetch,
    isFetching,
  } = useQuery<SelfAssessmentTemplate | null>({
    queryKey: candidateKeys.selfAssessment.template(),
    queryFn: async () => {
      const res = await selfAssessmentApi.getTemplate();
      return res.data ?? null;
    },
    staleTime: 60 * 1000,
    retry: false,
  });

  const handleReset = () => {
    setScores({});
    setNotes({});
    setSubmitError(null);
  };

  const handleSubmit = async () => {
    if (!template || template.skills.length === 0) {
      return;
    }
    const scoresPayload = template.skills
      .filter((skill) => scores[skill.skillId] !== undefined)
      .map((skill) => ({
        skillId: skill.skillId,
        score: scores[skill.skillId],
        note: notes[skill.skillId]?.trim() || undefined,
      }));

    if (scoresPayload.length === 0) {
      const msg = "Vui lòng tự đánh giá ít nhất 1 kỹ năng trước khi gửi.";
      setSubmitError(msg);
      toast.error(msg);
      return;
    }

    setSubmitError(null);
    setIsSubmitting(true);
    try {
      await selfAssessmentApi.submit({
        templateId: template.templateId,
        scores: scoresPayload,
      });

      await Promise.all([
        queryClient.invalidateQueries({ queryKey: candidateKeys.skills.all() }),
        queryClient.invalidateQueries({ queryKey: candidateKeys.learning.all() }),
        queryClient.invalidateQueries({ queryKey: candidateKeys.profile.all() }),
        queryClient.invalidateQueries({ queryKey: candidateKeys.selfAssessment.all() }),
      ]);

      toast.success("Đã gửi bản tự đánh giá năng lực thành công!");
      navigate("/profile/skill-comparison");
    } catch (error) {
      const msg = extractErrorMessage(
        error,
        "Không thể gửi bản tự đánh giá. Vui lòng thử lại sau."
      );
      setSubmitError(msg);
      toast.error(msg);
    } finally {
      setIsSubmitting(false);
    }
  };

  const activeSkills = template?.skills ?? [];

  return (
    <div className="container mx-auto py-8 px-4 max-w-4xl space-y-6 animate-in fade-in slide-in-from-bottom-4 duration-500">
      <div className="bg-gradient-to-r from-slate-900 via-slate-800 to-primary-dark p-6 rounded-2xl text-white shadow-2xs relative overflow-hidden">
        <div className="absolute -right-10 -top-10 w-40 h-40 bg-white/10 rounded-full blur-2xl pointer-events-none"></div>
        <div className="relative z-10 flex items-center gap-4">
          <div className="bg-white/15 p-3 rounded-xl backdrop-blur-sm border border-white/20">
            <ClipboardCheck className="w-8 h-8 text-primary-light" />
          </div>
          <div>
            <h1 className="text-2xl font-bold">Tự đánh giá năng lực</h1>
            <p className="text-red-100 mt-1 text-sm">
              Khung: {template?.name || "Đang tải khung tiêu chí..."}
            </p>
          </div>
        </div>
      </div>

      {submitError && (
        <div
          role="alert"
          className="flex items-start gap-3 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
        >
          <AlertCircle className="w-5 h-5 shrink-0 text-red-600 mt-0.5" />
          <div>
            <p className="font-semibold">Không thể gửi bản tự đánh giá</p>
            <p className="mt-0.5">{submitError}</p>
          </div>
        </div>
      )}

      {isLoading ? (
        <div className="space-y-4">
          <Skeleton className="h-28 w-full rounded-2xl" />
          <Skeleton className="h-64 w-full rounded-2xl" />
        </div>
      ) : isError ? (
        <ListErrorState
          title="Không tải được khung tự đánh giá"
          message="Vui lòng kiểm tra kết nối và thử lại."
          onRetry={() => void refetch()}
          isRetrying={isFetching}
        />
      ) : activeSkills.length === 0 ? (
        <EmptyState
          icon={<ClipboardCheck className="w-6 h-6" />}
          title="Chưa có khung tiêu chí tự đánh giá"
          description="Hệ thống chưa tìm thấy tiêu chí kỹ năng khả dụng cho mục tiêu của bạn."
        />
      ) : (
        <>
          <Card className="border-gray-200 shadow-sm">
            <CardContent className="p-6 md:p-8 space-y-8">
              {activeSkills.map((skill, index) => {
                const rawScore = scores[skill.skillId];
                const hasScore = rawScore !== undefined;
                const sliderValue = rawScore ?? 0;
                return (
                  <div key={skill.skillId} className="space-y-4">
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                      <div>
                        <h3 className="font-semibold text-lg text-gray-900 flex items-center gap-2">
                          <span className="bg-red-100 text-red-700 text-xs py-1 px-2.5 rounded-md font-bold">
                            #{index + 1}
                          </span>
                          {skill.skillName}
                        </h3>
                        <p className="text-sm text-gray-500 mt-1">
                          {skill.description ||
                            "Đánh giá mức độ thành thạo và khả năng áp dụng thực tế"}
                        </p>
                      </div>
                      <div className="text-right sm:text-right text-left flex items-center sm:justify-end gap-2">
                        {hasScore ? (
                          <>
                            <span>
                              <span className="text-3xl font-black text-red-600">
                                {rawScore}
                              </span>
                              <span className="text-sm font-medium text-gray-400">
                                /100
                              </span>
                            </span>
                            <button
                              type="button"
                              onClick={() =>
                                setScores((prev) => {
                                  const next = { ...prev };
                                  delete next[skill.skillId];
                                  return next;
                                })
                              }
                              className="text-xs text-gray-500 hover:text-gray-800 underline"
                            >
                              Bỏ chọn
                            </button>
                          </>
                        ) : (
                          <>
                            <span className="inline-flex items-center rounded-md bg-gray-100 px-2.5 py-1 text-xs font-medium text-gray-600">
                              Chưa đánh giá
                            </span>
                            <button
                              type="button"
                              onClick={() =>
                                setScores((prev) => ({
                                  ...prev,
                                  [skill.skillId]: 0,
                                }))
                              }
                              className="text-xs text-gray-500 hover:text-primary underline"
                            >
                              Chấm 0 điểm
                            </button>
                          </>
                        )}
                      </div>
                    </div>

                    <div className="space-y-3">
                      <input
                        type="range"
                        min={0}
                        max={100}
                        step={1}
                        aria-label={`Điểm tự đánh giá ${skill.skillName}`}
                        value={sliderValue}
                        onChange={(e) =>
                          setScores((prev) => ({
                            ...prev,
                            [skill.skillId]: Number(e.target.value),
                          }))
                        }
                        className="w-full h-2 bg-slate-200 rounded-lg appearance-none cursor-pointer accent-primary"
                      />
                      <input
                        type="text"
                        aria-label={`Ghi chú ${skill.skillName}`}
                        placeholder="Nhập ghi chú hoặc minh chứng năng lực..."
                        className="w-full p-3 border border-border rounded-lg text-sm bg-surface focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition-all text-foreground"
                        value={notes[skill.skillId] ?? ""}
                        onChange={(e) =>
                          setNotes((prev) => ({
                            ...prev,
                            [skill.skillId]: e.target.value,
                          }))
                        }
                      />
                    </div>
                    {index !== activeSkills.length - 1 && (
                      <Separator className="mt-8" />
                    )}
                  </div>
                );
              })}
            </CardContent>
          </Card>

          <div className="flex flex-col-reverse sm:flex-row justify-between items-center gap-3 pt-4">
            <button
              type="button"
              onClick={handleReset}
              className="px-4 py-2 text-sm text-gray-600 hover:text-gray-900 flex items-center gap-1.5 transition-colors"
            >
              <RotateCcw className="w-4 h-4" /> Đặt lại điểm mặc định
            </button>
            <div className="flex flex-col-reverse sm:flex-row gap-3 w-full sm:w-auto">
              <button
                type="button"
                onClick={handleBack}
                className="px-6 py-2.5 border border-border rounded-lg text-foreground font-medium hover:bg-slate-100 w-full sm:w-auto transition-colors"
              >
                Hủy bỏ
              </button>
              <button
                type="button"
                onClick={handleSubmit}
                disabled={isSubmitting || isLoading}
                className="px-6 py-2.5 bg-primary hover:bg-primary-hover text-white rounded-lg font-medium flex items-center justify-center gap-2 disabled:opacity-50 w-full sm:w-auto shadow-2xs transition-colors"
              >
                {isSubmitting ? (
                  <Save className="w-4 h-4 animate-pulse" />
                ) : (
                  <ArrowRight className="w-4 h-4" />
                )}
                {isSubmitting ? "Đang gửi..." : "Gửi tự đánh giá"}
              </button>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
