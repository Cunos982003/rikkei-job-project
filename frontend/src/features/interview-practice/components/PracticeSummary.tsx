import React, { useState } from "react";
import { Trophy, ArrowRight, ChevronDown } from "lucide-react";
import type { InterviewPracticeItem } from "../../../api/endpoints/interviewPractice.api";
import { Card, CardContent } from "../../../components/common/Card";
import { Button } from "../../../components/common/Button";

interface PracticeSummaryProps {
  practice: InterviewPracticeItem;
  onBackToList: () => void;
}

export const PracticeSummary: React.FC<PracticeSummaryProps> = ({ practice, onBackToList }) => {
  const score = practice.overallScore ?? 0;
  const [expandedIds, setExpandedIds] = useState<Record<string, boolean>>({});

  const toggleQuestion = (questionId: string) => {
    setExpandedIds((prev) => ({
      ...prev,
      [questionId]: !prev[questionId],
    }));
  };

  const getScoreColor = (sc: number) => {
    if (sc >= 8) return "text-emerald-600 border-emerald-500 bg-emerald-50";
    if (sc >= 5) return "text-amber-600 border-amber-500 bg-amber-50";
    return "text-rose-600 border-rose-500 bg-rose-50";
  };

  return (
    <div className="space-y-6">
      <Card className="border-border shadow-xs overflow-hidden">
        <div className="bg-primary/5 border-b border-border p-6 text-center">
          <div className="inline-flex items-center justify-center p-3 bg-surface rounded-full shadow-xs mb-3 text-primary">
            <Trophy className="w-8 h-8" />
          </div>
          <h2 className="text-xl font-bold text-foreground">Kết Quả Luyện Phỏng Vấn</h2>
          <p className="text-xs text-muted mt-1">{practice.jobTitle}</p>
        </div>

        <CardContent className="p-6 space-y-6">
          <div className="flex flex-col sm:flex-row items-center justify-around gap-6 p-4 rounded-xl bg-slate-50 border border-slate-200">
            <div className="flex flex-col items-center">
              <span className="text-xs text-muted mb-1 font-medium">Điểm trung bình</span>
              <div className={`w-20 h-20 rounded-full border-4 flex items-center justify-center font-bold text-2xl ${getScoreColor(score)}`}>
                {score}
              </div>
              <span className="text-[11px] text-muted mt-1">Thang điểm 10</span>
            </div>

            <div className="flex-1 space-y-2">
              <h4 className="text-xs font-bold text-foreground uppercase tracking-wide">
                Đánh giá tổng quát từ AI
              </h4>
              <p className="text-xs text-slate-700 leading-relaxed whitespace-pre-line bg-surface p-3.5 rounded-lg border border-border">
                {practice.summary || "Đã hoàn thành các câu hỏi phỏng vấn."}
              </p>
            </div>
          </div>

          <div className="space-y-3">
            <h3 className="text-sm font-bold text-foreground">Chi tiết từng câu hỏi</h3>
            <div className="space-y-3">
              {practice.questions.map((q) => {
                const isExpanded = Boolean(expandedIds[q.id]);
                return (
                  <div
                    key={q.id}
                    className="rounded-xl border border-border bg-surface text-xs overflow-hidden transition-colors"
                  >
                    <button
                      type="button"
                      onClick={() => toggleQuestion(q.id)}
                      aria-expanded={isExpanded}
                      className="w-full p-3.5 flex items-center justify-between gap-3 text-left hover:bg-slate-50/80 transition-colors cursor-pointer"
                    >
                      <span className="font-semibold text-foreground">
                        Câu {q.qOrder} ({q.type}): {q.question}
                      </span>
                      <div className="flex items-center gap-2 shrink-0">
                        <span className="font-bold text-primary">
                          {q.score !== null && q.score !== undefined ? `${q.score} / 10` : "Chưa chấm"}
                        </span>
                        <ChevronDown
                          className={`w-4 h-4 text-muted transition-transform duration-200 ${
                            isExpanded ? "rotate-180" : ""
                          }`}
                        />
                      </div>
                    </button>

                    {isExpanded && (
                      <div className="px-3.5 pb-3.5 pt-2 border-t border-border/70 space-y-2.5 bg-slate-50/40">
                        <div className="rounded-lg bg-surface border border-slate-200/80 px-3 py-2 text-slate-700">
                          <span className="font-semibold text-slate-800 block mb-0.5">
                            Câu trả lời của bạn:
                          </span>
                          {q.answer && q.answer.trim() ? (
                            <span className="whitespace-pre-line">{q.answer}</span>
                          ) : (
                            <span className="italic text-slate-400">
                              {q.timedOut ? "Chưa trả lời (hết giờ)" : "Chưa có câu trả lời"}
                            </span>
                          )}
                        </div>

                        {q.feedback && (
                          <div className="rounded-lg bg-surface border border-slate-200/80 px-3 py-2 text-slate-700">
                            <span className="font-semibold text-slate-800 block mb-0.5">
                              Nhận xét của AI:
                            </span>
                            <p className="whitespace-pre-line leading-relaxed">{q.feedback}</p>
                          </div>
                        )}

                        {q.suggestion && (
                          <div className="rounded-lg bg-blue-50/70 border border-blue-200/80 px-3 py-2 text-blue-900">
                            <span className="font-semibold block mb-0.5">
                              Gợi ý trả lời từ AI:
                            </span>
                            <p className="whitespace-pre-line leading-relaxed">{q.suggestion}</p>
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>

          <div className="flex items-center justify-center pt-2">
            <Button variant="primary" size="md" onClick={onBackToList} rightIcon={<ArrowRight className="w-4 h-4" />}>
              Quay về danh sách luyện tập
            </Button>
          </div>
        </CardContent>
      </Card>
    </div>
  );
};
