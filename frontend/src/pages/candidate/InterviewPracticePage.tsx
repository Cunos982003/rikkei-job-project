import React, { useCallback, useEffect, useRef, useState } from "react";
import { useParams, useNavigate } from "react-router-dom";
import { ArrowLeft, CheckCircle2 } from "lucide-react";
import {
  useInterviewPractice,
  useStartQuestion,
  useSubmitAnswer,
  useFinishPractice,
} from "../../features/interview-practice/hooks/useInterviewPractice";
import { QuestionCard } from "../../features/interview-practice/components/QuestionCard";
import { PracticeSummary } from "../../features/interview-practice/components/PracticeSummary";
import type { PracticeQuestion } from "../../api/endpoints/interviewPractice.api";
import { Button } from "../../components/common/Button";

export const InterviewPracticePage: React.FC = () => {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const [activeQuestionIndex, setActiveQuestionIndex] = useState(0);

  const { data: practice, isLoading } = useInterviewPractice(id);
  const startQuestionMutation = useStartQuestion(id || "");
  const submitAnswerMutation = useSubmitAnswer(id || "");
  const finishMutation = useFinishPractice(id || "");
  const initializedPracticeRef = useRef<string | null>(null);
  const startedQuestionsRef = useRef<Set<string>>(new Set());

  const questions = practice?.questions || [];
  const currentQuestion = questions[activeQuestionIndex];
  const isFinished = practice?.status === "DONE";

  useEffect(() => {
    if (!practice || initializedPracticeRef.current === practice.id) return;
    initializedPracticeRef.current = practice.id;
    const firstUnansweredIdx = (practice.questions || []).findIndex(
      (q) => !q.answer || !q.answer.trim()
    );
    if (firstUnansweredIdx >= 0) {
      setActiveQuestionIndex(firstUnansweredIdx);
    }
  }, [practice]);

  useEffect(() => {
    if (!currentQuestion || isFinished) return;
    const answered = currentQuestion.score !== null && currentQuestion.score !== undefined;
    if (!answered && !currentQuestion.startedAt && !startedQuestionsRef.current.has(currentQuestion.id)) {
      startedQuestionsRef.current.add(currentQuestion.id);
      startQuestionMutation.mutate(currentQuestion.id);
    }
  }, [currentQuestion, isFinished, startQuestionMutation]);

  const handleSubmitAnswer = useCallback(
    (answer: string, autoSubmitted = false) => {
      if (!currentQuestion) return;
      submitAnswerMutation.mutate({
        questionId: currentQuestion.id,
        payload: { answer, autoSubmitted },
      });
    },
    [currentQuestion, submitAnswerMutation]
  );

  if (isLoading) {
    return (
      <div className="space-y-4 max-w-3xl mx-auto py-8 animate-pulse">
        <div className="h-10 bg-slate-200/80 rounded-lg w-1/3" />
        <div className="h-64 bg-slate-200/80 rounded-xl" />
      </div>
    );
  }

  if (!practice) {
    return (
      <div className="text-center py-12 space-y-3">
        <p className="text-sm font-semibold text-foreground">
          Không tìm thấy buổi luyện phỏng vấn
        </p>
        <Button variant="outline" size="sm" onClick={() => navigate("/candidate/career/interviews")}>
          Quay lại danh sách
        </Button>
      </div>
    );
  }

  const answeredCount = questions.filter((q: PracticeQuestion) => q.score !== null && q.score !== undefined).length;
  const firstUnansweredIndex = questions.findIndex(
    (q: PracticeQuestion) => q.score === null || q.score === undefined
  );
  const maxReachableIndex =
    firstUnansweredIndex === -1 ? Math.max(0, questions.length - 1) : firstUnansweredIndex;

  const handleNextQuestion = () => {
    const currentAnswered =
      currentQuestion && currentQuestion.score !== null && currentQuestion.score !== undefined;
    if (!currentAnswered) return;
    if (activeQuestionIndex < questions.length - 1) {
      setActiveQuestionIndex((prev) => prev + 1);
    } else {
      // Đã tới câu cuối
      handleFinish();
    }
  };

  const handleFinish = () => {
    finishMutation.mutate(undefined, {
      onSuccess: () => {
        // Will refetch and switch to summary view
      },
    });
  };

  return (
    <div className="max-w-3xl mx-auto space-y-6 pb-12">
      {/* Top back bar */}
      <div className="flex items-center justify-between">
        <Button
          variant="outline"
          size="sm"
          onClick={() => navigate("/candidate/career/interviews")}
          leftIcon={<ArrowLeft className="w-4 h-4" />}
        >
          Quay lại
        </Button>

        {!isFinished && questions.length > 0 && (
          <div className="flex items-center gap-3">
            <span className="text-xs text-muted">
              Đã trả lời: <strong className="text-primary">{answeredCount}</strong> / {questions.length}
            </span>
            <Button
              variant="primary"
              size="sm"
              isLoading={finishMutation.isPending}
              disabled={answeredCount === 0 || finishMutation.isPending}
              onClick={handleFinish}
              leftIcon={<CheckCircle2 className="w-4 h-4" />}
            >
              Hoàn thành luyện tập
            </Button>
          </div>
        )}
      </div>

      {isFinished ? (
        <PracticeSummary practice={practice} onBackToList={() => navigate("/candidate/career/interviews")} />
      ) : (
        <div className="space-y-6">
          {/* Question pagination steps */}
          <div className="flex items-center justify-between gap-1 overflow-x-auto pb-1">
            {questions.map((q: PracticeQuestion, idx: number) => {
              const answered = q.score !== null && q.score !== undefined;
              const isActive = idx === activeQuestionIndex;
              const isLockedStep = idx > maxReachableIndex;
              return (
                <button
                  key={q.id}
                  type="button"
                  disabled={isLockedStep}
                  onClick={() => {
                    if (!isLockedStep) setActiveQuestionIndex(idx);
                  }}
                  title={
                    isLockedStep
                      ? "Vui lòng hoàn thành các câu trước đó"
                      : answered
                      ? "Xem lại câu trả lời và nhận xét (chỉ đọc)"
                      : undefined
                  }
                  className={`flex-1 min-w-[50px] py-2 px-1 text-xs font-semibold rounded-lg border transition-all text-center select-none ${
                    isLockedStep
                      ? "border-border bg-slate-100 text-slate-400 cursor-not-allowed opacity-60"
                      : isActive
                      ? "border-primary bg-primary text-white shadow-xs cursor-pointer"
                      : answered
                      ? "border-emerald-300 bg-emerald-50 text-emerald-800 hover:bg-emerald-100/70 cursor-pointer"
                      : "border-border bg-surface text-muted hover:bg-slate-50 cursor-pointer"
                  }`}
                >
                  Câu {q.qOrder}
                </button>
              );
            })}
          </div>

          {/* Current Question */}
          {currentQuestion && (
            <QuestionCard
              key={currentQuestion.id}
              question={currentQuestion}
              totalQuestions={questions.length}
              onSubmit={handleSubmitAnswer}
              isSubmitting={submitAnswerMutation.isPending}
              onNext={handleNextQuestion}
              isLastQuestion={activeQuestionIndex === questions.length - 1}
            />
          )}
        </div>
      )}
    </div>
  );
};

export default InterviewPracticePage;
