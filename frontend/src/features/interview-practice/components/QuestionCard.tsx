import React, { useEffect, useRef, useState } from "react";
import { Send, CheckCircle2, AlertCircle, HelpCircle, Clock, Lock } from "lucide-react";
import type { PracticeQuestion } from "../../../api/endpoints/interviewPractice.api";
import { Card, CardContent } from "../../../components/common/Card";
import { Button } from "../../../components/common/Button";
import { Badge } from "../../../components/common/Badge";

interface QuestionCardProps {
  question: PracticeQuestion;
  totalQuestions: number;
  onSubmit: (answer: string, autoSubmitted?: boolean) => void;
  isSubmitting: boolean;
  onNext?: () => void;
  isLastQuestion?: boolean;
}

function computeRemainingSeconds(deadlineAt?: string | null): number | null {
  if (!deadlineAt) return null;
  const deadlineMs = new Date(deadlineAt).getTime();
  if (Number.isNaN(deadlineMs)) return null;
  return Math.max(0, Math.ceil((deadlineMs - Date.now()) / 1000));
}

function formatCountdown(seconds: number): string {
  const mins = Math.floor(seconds / 60);
  const secs = seconds % 60;
  return `${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
}

export const QuestionCard: React.FC<QuestionCardProps> = ({
  question,
  totalQuestions,
  onSubmit,
  isSubmitting,
  onNext,
  isLastQuestion,
}) => {
  const [answerText, setAnswerText] = useState(question.answer || "");
  const [remainingSeconds, setRemainingSeconds] = useState<number | null>(() =>
    computeRemainingSeconds(question.deadlineAt)
  );
  const answerRef = useRef(answerText);
  const autoSubmittedIdRef = useRef<string | null>(null);
  const isAnswered = question.score !== null && question.score !== undefined;

  useEffect(() => {
    answerRef.current = answerText;
  }, [answerText]);

  useEffect(() => {
    if (isAnswered || question.timedOut || !question.deadlineAt) {
      return;
    }

    const tick = () => {
      const next = computeRemainingSeconds(question.deadlineAt);
      setRemainingSeconds(next);
      if (next === 0 && autoSubmittedIdRef.current !== question.id && !isSubmitting) {
        autoSubmittedIdRef.current = question.id;
        onSubmit(answerRef.current.trim(), true);
      }
    };

    const initId = window.setTimeout(tick, 0);
    const timerId = window.setInterval(tick, 1000);
    return () => {
      window.clearTimeout(initId);
      window.clearInterval(timerId);
    };
  }, [question.id, question.deadlineAt, question.timedOut, isAnswered, isSubmitting, onSubmit]);

  const displayRemainingSeconds =
    isAnswered || question.timedOut || !question.deadlineAt ? null : remainingSeconds;
  const isExpired = displayRemainingSeconds === 0;
  const isLocked = Boolean(question.timedOut) || (isExpired && !isAnswered);
  const isReadOnly = isAnswered || isLocked;

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!answerText.trim() || isSubmitting || isReadOnly) return;
    onSubmit(answerText.trim(), false);
  };

  const getScoreVariant = (score: number) => {
    if (score >= 8) return "bg-emerald-50 text-emerald-700 border-emerald-200";
    if (score >= 5) return "bg-amber-50 text-amber-700 border-amber-200";
    return "bg-rose-50 text-rose-700 border-rose-200";
  };

  return (
    <Card className="border-border shadow-xs">
      <CardContent className="p-6 space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-border pb-3">
          <div className="flex items-center gap-2">
            <span className="text-xs font-bold px-2.5 py-1 rounded-md bg-primary-light text-primary border border-primary-border">
              Câu {question.qOrder} / {totalQuestions}
            </span>
            <Badge variant={question.type === "TECH" ? "verified" : "default"}>
              {question.type === "TECH" ? "Kỹ thuật (TECH)" : "Hành vi (BEHAVIOR)"}
            </Badge>
          </div>
          <div className="flex items-center gap-2">
            {!isAnswered && displayRemainingSeconds !== null && (
              <div
                className={`px-3 py-1 rounded-full text-xs font-bold border flex items-center gap-1.5 ${
                  displayRemainingSeconds <= 30
                    ? "bg-rose-50 text-rose-700 border-rose-300 animate-pulse"
                    : displayRemainingSeconds <= 60
                    ? "bg-amber-50 text-amber-700 border-amber-300"
                    : "bg-slate-50 text-slate-700 border-border"
                }`}
              >
                <Clock className="w-3.5 h-3.5" />
                <span>{isExpired ? "Hết giờ (00:00)" : formatCountdown(displayRemainingSeconds)}</span>
              </div>
            )}
            {question.timedOut && (
              <span className="px-2.5 py-1 rounded-full text-[11px] font-semibold bg-rose-50 text-rose-700 border border-rose-200 flex items-center gap-1">
                <Lock className="w-3 h-3" />
                Hết giờ - Đã khóa
              </span>
            )}
            {isAnswered && (
              <div className={`px-3 py-1 rounded-full text-xs font-bold border ${getScoreVariant(question.score!)} flex items-center gap-1`}>
                <CheckCircle2 className="w-3.5 h-3.5" />
                Điểm: {question.score} / 10
              </div>
            )}
          </div>
        </div>

        <div>
          <h3 className="text-base font-semibold text-foreground leading-relaxed flex items-start gap-2">
            <HelpCircle className="w-5 h-5 text-primary shrink-0 mt-0.5" />
            <span>{question.question}</span>
          </h3>
        </div>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label className="block text-xs font-medium text-muted mb-1.5">
              Câu trả lời của bạn:
            </label>
              <textarea
              rows={5}
              value={answerText}
              onChange={(e) => setAnswerText(e.target.value)}
              disabled={isSubmitting || isReadOnly}
              readOnly={isReadOnly}
              placeholder={
                isLocked
                  ? "Câu hỏi này đã hết thời gian 180 giây và đã bị khóa."
                  : "Nhập câu trả lời chi tiết và dẫn chứng kinh nghiệm thực tế của bạn..."
              }
              className="w-full text-sm rounded-xl border border-border bg-surface p-3.5 focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition-all disabled:opacity-75 disabled:bg-slate-50 resize-none"
            />
          </div>

          <div className="flex items-center justify-between">
            <span className="text-xs text-muted">
              {isAnswered
                ? "Đã nộp câu trả lời · Chế độ chỉ xem"
                : `${answerText.trim().length} ký tự`}
            </span>
            <div className="flex items-center gap-2">
              {!isReadOnly && (
                <Button
                  type="submit"
                  variant="primary"
                  size="sm"
                  isLoading={isSubmitting}
                  disabled={!answerText.trim() || isSubmitting}
                  leftIcon={<Send className="w-3.5 h-3.5" />}
                >
                  Gửi câu trả lời
                </Button>
              )}
              {(isAnswered || isLocked) && onNext && (
                <Button
                  type="button"
                  variant={isLocked ? "primary" : "outline"}
                  size="sm"
                  onClick={onNext}
                >
                  {isLastQuestion ? "Xem tổng kết" : "Câu tiếp theo →"}
                </Button>
              )}
            </div>
          </div>
        </form>

        {isAnswered && (
          <div className="mt-5 pt-4 border-t border-border space-y-3 bg-slate-50/70 -mx-6 -mb-6 p-6 rounded-b-xl">
            <div className="flex items-start gap-2">
              <AlertCircle className="w-4 h-4 text-primary shrink-0 mt-0.5" />
              <div>
                <span className="text-xs font-bold text-foreground block mb-0.5">Nhận xét của AI:</span>
                <p className="text-xs text-slate-700 leading-relaxed">{question.feedback}</p>
              </div>
            </div>

            {question.suggestion && (
              <div className="p-3 bg-blue-50 border border-blue-200 rounded-lg text-xs text-blue-900 leading-relaxed">
                <span className="font-semibold block mb-0.5">💡 Gợi ý cải thiện:</span>
                {question.suggestion}
              </div>
            )}
          </div>
        )}
      </CardContent>
    </Card>
  );
};
