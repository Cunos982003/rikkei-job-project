import React from "react";
import { createPortal } from "react-dom";
import { X, User, Calendar, Clock, Star, Briefcase, FileText, ArrowRight, CheckCircle, AlertCircle, Download, Info } from "lucide-react";
import { cn } from "../../utils/cn";
import { Card, CardHeader, CardTitle, CardContent } from "../ui/card";
import { Button } from "../common/Button";
import { Badge } from "../common/Badge";
import type { BoardCard, RecruitmentStatus } from "../../api/endpoints/board.api";
import type { InterviewRoundSummary } from "../../api/endpoints/recruitment.api";
import { BOARD_COLUMN_LABELS, BOARD_COLUMN_COLORS } from "../../api/endpoints/board.api";

interface BoardSidebarProps {
  card: BoardCard;
  status: RecruitmentStatus;
  isOpen: boolean;
  onClose: () => void;
  isReadOnly?: boolean;
  availableTransitions: RecruitmentStatus[];
  onTransition: (newStatus: RecruitmentStatus) => void;
  onScheduleInterview: () => void;
  onRecordResult: () => void;
  onSendOffer: () => void;
  rounds?: InterviewRoundSummary[];
  roundsLoading?: boolean;
  onSelectRoundDetail?: (round: InterviewRoundSummary) => void;
  transitionMutation: {
    isPending: boolean;
  };
}

export const BoardSidebar: React.FC<BoardSidebarProps> = function BoardSidebar({
  card,
  status,
  isOpen,
  onClose,
  isReadOnly = false,
  availableTransitions,
  onTransition,
  onScheduleInterview,
  onRecordResult,
  onSendOffer,
  rounds = [],
  roundsLoading = false,
  onSelectRoundDetail,
  transitionMutation,
}) {
  if (!isOpen || !card) return null;

  const formatDate = (dateString: string | null | undefined): string => {
    if (!dateString) return "—";
    try {
      const date = new Date(dateString);
      return date.toLocaleDateString("vi-VN", {
        day: "2-digit",
        month: "2-digit",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit",
      });
    } catch {
      return "—";
    }
  };

  const formatMatchScore = (score: number | null): string => {
    if (score === null || score === undefined) return "Chưa có điểm";
    return `${score}%`;
  };

  const getMatchScoreVariant = (score: number | null): "verified" | "self" | "warning" | "danger" | "default" => {
    if (score === null || score === undefined) return "default";
    if (score >= 80) return "verified";
    if (score >= 60) return "self";
    if (score >= 40) return "warning";
    return "danger";
  };

  const sidebarContent = (
    <div className="fixed right-0 top-0 z-[40] h-full w-full max-w-lg sm:max-w-xl lg:max-w-2xl bg-background shadow-xl border-l border-border animate-in slide-in-from-right flex flex-col">
      {/* Header */}
      <div className="flex items-center justify-between p-4 border-b border-border sticky top-0 bg-background z-10">
        <div className="flex items-center gap-3 flex-1">
          <div className="h-10 w-10 rounded-full bg-primary/10 flex items-center justify-center">
            <User className="h-5 w-5 text-primary" />
          </div>
          <div className="min-w-0">
            <h3 className="text-lg font-semibold text-foreground truncate">{card.candidateName}</h3>
            <p className="text-sm text-muted">ID đơn: {card.applicationId.slice(0, 8)}...</p>
          </div>
        </div>
        <Button variant="ghost" size="sm" onClick={onClose} className="shrink-0" aria-label="Đóng">
          <X className="h-5 w-5" />
        </Button>
      </div>

      {/* Content */}
      <div className="flex-1 overflow-y-auto p-4 space-y-6">
        {/* Status & Match Score */}
        <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4 p-4 bg-slate-50 rounded-xl">
          <div className="flex items-center gap-3">
            <Badge
              variant={getMatchScoreVariant(card.matchScore)}
              size="md"
              showIcon={card.matchScore !== null && card.matchScore !== undefined}
              className="text-sm"
            >
              <Star className="h-3 w-3 mr-1" />
              Độ phù hợp: {formatMatchScore(card.matchScore)}
            </Badge>
            <Badge
              className={cn("text-sm", BOARD_COLUMN_COLORS[status])}
            >
              <span className="flex items-center gap-1.5">
                {BOARD_COLUMN_LABELS[status]}
              </span>
            </Badge>
          </div>
          <div className="flex items-center gap-2 text-xs text-muted">
            <Calendar className="h-3 w-3" />
            <span>Nộp: {formatDate(card.appliedAt)}</span>
          </div>
        </div>

        {/* Quick Actions - Transition Buttons */}
        {!isReadOnly && availableTransitions.length > 0 && (
          <div>
            <h3 className="text-sm font-medium text-foreground mb-3 flex items-center gap-2">
              <ArrowRight className="h-4 w-4" />
              Chuyển trạng thái nhanh
            </h3>
            <div className="flex flex-wrap gap-2">
              {availableTransitions.map((newStatus) => (
                <Button
                  key={newStatus}
                  size="sm"
                  onClick={() => onTransition(newStatus)}
                  disabled={transitionMutation.isPending}
                  className={cn(BOARD_COLUMN_COLORS[newStatus], "whitespace-nowrap")}
                >
                  {BOARD_COLUMN_LABELS[newStatus]}
                </Button>
              ))}
            </div>
          </div>
        )}

        {/* Detailed Info Sections */}
        <div className="space-y-4">
          {/* Candidate Info */}
          <Card className="border border-border">
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <User className="h-4 w-4" />
                Thông tin ứng viên
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3">
              <div className="grid grid-cols-2 gap-4">
                <div>
                  <label className="text-xs text-muted block mb-1">ID đơn ứng tuyển</label>
                  <p className="text-sm font-medium font-mono text-foreground">{card.applicationId.slice(0, 12)}...</p>
                </div>
                <div>
                  <label className="text-xs text-muted block mb-1">ID ứng viên</label>
                  <p className="text-sm font-medium font-mono text-foreground">{card.candidateId.slice(0, 12)}...</p>
                </div>
                <div className="col-span-2">
                  <label className="text-xs text-muted block mb-1">Ngày nộp đơn</label>
                  <p className="text-sm text-foreground">{formatDate(card.appliedAt)}</p>
                </div>
                {card.nextInterviewAt && (
                  <div className="col-span-2">
                    <label className="text-xs text-muted block mb-1">Lịch phỏng vấn gần nhất</label>
                    <p className="text-sm text-info flex items-center gap-1.5">
                      <Clock className="h-3 w-3" />
                      {formatDate(card.nextInterviewAt)}
                    </p>
                  </div>
                )}
              </div>
            </CardContent>
          </Card>

          {/* CV Info */}
          <Card className="border border-border">
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <FileText className="h-4 w-4" />
                Hồ sơ CV
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3">
              <div className="grid grid-cols-2 gap-4">
                <div>
                  <label className="text-xs text-muted block mb-1">CV ID</label>
                  <p className="text-sm font-medium font-mono text-foreground">
                    {card.cvId ? card.cvId.slice(0, 12) + "..." : "Chưa đính kèm CV"}
                  </p>
                </div>
                <div>
                  <label className="text-xs text-muted block mb-1">Độ phù hợp</label>
                  <p className="text-sm text-foreground">{formatMatchScore(card.matchScore)}</p>
                </div>
              </div>
            </CardContent>
          </Card>

          {/* Actions - Show based on status */}
          {!isReadOnly && (
            <Card className="border border-border">
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <Briefcase className="h-4 w-4" />
                  Hành động
                </CardTitle>
              </CardHeader>
              <CardContent className="space-y-3">
                {/* Đặt lịch phỏng vấn - only for SCREENING and INTERVIEW */}
                {(status === "SCREENING" || status === "INTERVIEW") && (
                  <Button
                    onClick={onScheduleInterview}
                    leftIcon={<Calendar className="h-4 w-4" />}
                    className="flex-1"
                  >
                    Đặt lịch phỏng vấn
                  </Button>
                )}

                {/* Ghi kết quả PV - only for INTERVIEW */}
                {status === "INTERVIEW" && (
                  <Button
                    onClick={onRecordResult}
                    leftIcon={<CheckCircle className="h-4 w-4" />}
                    className="flex-1"
                  >
                    Ghi kết quả PV
                  </Button>
                )}

                {/* Gửi Offer - only for OFFER */}
                {status === "OFFER" && (
                  <Button
                    variant="primary"
                    onClick={onSendOffer}
                    leftIcon={<Briefcase className="h-4 w-4" />}
                    className="flex-1"
                  >
                    Gửi Offer
                  </Button>
                )}

                {/* Lịch sử các vòng phỏng vấn & Điểm */}
                <div className="pt-3 mt-3 border-t border-border space-y-2.5">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-semibold text-foreground">
                      Các vòng phỏng vấn đã tham gia ({rounds.length})
                    </span>
                  </div>
                  {roundsLoading ? (
                    <p className="text-xs text-muted">Đang tải danh sách vòng phỏng vấn...</p>
                  ) : rounds.length === 0 ? (
                    <p className="text-xs text-muted">Ứng viên chưa tham gia vòng phỏng vấn nào.</p>
                  ) : (
                    <div className="space-y-2">
                      {rounds.map((round) => {
                        const resultMeta =
                          round.result === "PASS"
                            ? { label: "Đạt (PASS)", variant: "verified" as const }
                            : round.result === "FAIL"
                            ? { label: "Không đạt (FAIL)", variant: "danger" as const }
                            : { label: "Chờ kết quả", variant: "warning" as const };
                        const timeStr = round.schedule?.startAt
                          ? formatDate(round.schedule.startAt)
                          : round.scheduledAt
                          ? formatDate(round.scheduledAt)
                          : null;
                        return (
                          <div
                            key={round.id}
                            className="rounded-xl border border-border bg-background/60 p-3 flex items-center justify-between gap-3"
                          >
                            <div className="min-w-0 space-y-1">
                              <div className="flex flex-wrap items-center gap-1.5">
                                <span className="text-xs font-semibold text-foreground truncate">
                                  Vòng {round.roundNo} - {round.name}
                                </span>
                                <Badge variant={resultMeta.variant} size="sm">
                                  {resultMeta.label}
                                </Badge>
                              </div>
                              <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[11px] text-muted">
                                <span>
                                  Điểm:{" "}
                                  <strong className="text-foreground">
                                    {round.score !== null && round.score !== undefined
                                      ? `${round.score}/100`
                                      : "Chưa chấm"}
                                  </strong>
                                </span>
                                {timeStr && (
                                  <span className="inline-flex items-center gap-1">
                                    <Clock className="h-3 w-3" />
                                    {timeStr}
                                  </span>
                                )}
                              </div>
                            </div>
                            <Button
                              type="button"
                              size="sm"
                              variant="outline"
                              onClick={() => onSelectRoundDetail?.(round)}
                              leftIcon={<Info className="h-3.5 w-3.5" />}
                              className="shrink-0"
                            >
                              Chi tiết
                            </Button>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>
              </CardContent>
            </Card>
          )}

          {/* View/Download CV */}
          {!isReadOnly && (
            <Card className="border border-border">
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <FileText className="h-4 w-4" />
                  CV
                </CardTitle>
              </CardHeader>
              <CardContent className="space-y-2">
                <Button
                  variant="ghost"
                  onClick={() => {
                    console.log("View CV for:", card.cvId);
                  }}
                  leftIcon={<FileText className="h-4 w-4" />}
                  className="w-full justify-start"
                >
                  Xem CV chi tiết
                </Button>

                {card.cvId && (
                  <Button
                    variant="ghost"
                    onClick={() => {
                      console.log("Download CV for:", card.cvId);
                    }}
                    leftIcon={<Download className="h-4 w-4" />}
                    className="w-full justify-start"
                  >
                    Tải CV
                  </Button>
                )}
              </CardContent>
            </Card>
          )}

          {/* Read-only mode indicator */}
          {isReadOnly && (
            <Card className="bg-blue-50 border-blue-200">
              <CardContent className="pt-4">
                <div className="flex items-center gap-2 text-blue-700">
                  <AlertCircle className="h-4 w-4 shrink-0" />
                  <div>
                    <p className="font-medium">Chế độ chỉ đọc</p>
                    <p className="text-sm">Tài khoản STAFF chỉ có thể xem, không thể thực hiện hành động.</p>
                  </div>
                </div>
              </CardContent>
            </Card>
          )}
        </div>

        {/* Footer - Only one close button */}
        <div className="p-4 border-t border-border sticky bottom-0 bg-background/95 backdrop-blur-sm">
          <div className="flex items-center justify-end gap-2">
            <Button variant="ghost" size="sm" onClick={onClose}>
              <X className="h-4 w-4 mr-1" />
              Đóng
            </Button>
          </div>
        </div>
      </div>
    </div>
  );

  // Render via portal to avoid z-index issues with dnd-kit's stacking context
  // Drawer: z-[40], Dialog: z-[50], Toast: z-[60]
  return createPortal(sidebarContent, document.body);
};