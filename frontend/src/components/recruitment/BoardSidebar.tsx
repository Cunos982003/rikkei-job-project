import React, { useState } from "react";
import { createPortal } from "react-dom";
import { X, User, Calendar, Star, FileText, ArrowRight, CheckCircle, AlertCircle, Download, Copy, Upload, Mail, History, Clock, Briefcase, Info } from "lucide-react";
import { cn } from "../../utils/cn";
import { Card, CardHeader, CardTitle, CardContent } from "../ui/card";
import { Button } from "../common/Button";
import { Badge } from "../common/Badge";
import { Input } from "../common/Input";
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
  transitionMutation: {
    isPending: boolean;
  };
  rounds?: InterviewRoundSummary[];
  roundsLoading?: boolean;
  onSelectRoundDetail?: (round: InterviewRoundSummary) => void;
  onRecordResult?: () => void;
  onSendOffer?: () => void;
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
  transitionMutation,
  rounds,
  roundsLoading,
  onSelectRoundDetail,
  onRecordResult,
  onSendOffer,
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

  
  // Helper: Check if a string looks like an email
  const isEmail = (str: string): boolean => {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(str);
  };

  // Helper: Derive display name from email prefix
  const deriveNameFromEmail = (email: string): string => {
    const prefix = email.split('@')[0];
    return prefix.charAt(0).toUpperCase() + prefix.slice(1).replace(/[._]/g, ' ');
  };

  // Fix candidate name/email contradiction:
  // - If candidateName is email-like, use it as email and derive name from prefix
  // - Otherwise use candidateName as name, candidateEmail as email
  let displayName: string;
  let displayEmail: string;

  if (card.candidateName && isEmail(card.candidateName)) {
    // Backend returned email in candidateName field
    displayEmail = card.candidateName;
    displayName = card.candidateEmail && !isEmail(card.candidateEmail)
      ? card.candidateEmail
      : deriveNameFromEmail(card.candidateName);
  } else {
    // Normal case: candidateName is actual name
    displayName = card.candidateName ?? "Không có tên";
    displayEmail = card.candidateEmail ?? "";
  }

  // Copy to clipboard helper
  const copyToClipboard = (text: string, label: string) => {
    navigator.clipboard.writeText(text);
    // Could add toast notification here
    console.log(`Copied ${label}: ${text}`);
  };

  // Local state for quick note
  const [quickNote, setQuickNote] = useState("");

  const sidebarContent = (
    <div className="fixed right-0 top-0 z-[40] h-full w-full max-w-lg sm:max-w-xl lg:max-w-2xl bg-background shadow-xl border-l border-border animate-in slide-in-from-right flex flex-col">
      {/* Header - Compact with status badge */}
      <div className="flex items-start justify-between gap-3 p-4 border-b border-border sticky top-0 bg-background z-10">
        <div className="flex items-center gap-3 flex-1 min-w-0">
          <div className="h-10 w-10 rounded-full bg-primary/10 flex items-center justify-center shrink-0">
            <User className="h-5 w-5 text-primary" />
          </div>
          <div className="min-w-0 flex-1">
            <div className="flex items-center gap-2 flex-wrap">
              <h3 className="text-lg font-semibold text-foreground truncate">{displayName}</h3>
              {/* Status badge next to name */}
              <Badge className={cn("text-xs", BOARD_COLUMN_COLORS[status])} variant="outline">
                {BOARD_COLUMN_LABELS[status]}
              </Badge>
            </div>
            <p className="text-sm text-muted truncate">
              Vị trí: {(card as any).appliedPosition || "Chưa cập nhật"} | Nộp: {formatDate(card.appliedAt)}
            </p>
          </div>
        </div>
        <Button variant="outline" size="sm" onClick={onClose} className="shrink-0 bg-white text-red-700 hover:bg-red-50 border-red-300" aria-label="Đóng">
          <X className="h-5 w-5" />
        </Button>
      </div>

      {/* Content */}
      <div className="flex-1 overflow-y-auto p-4 space-y-4 pb-20">
        {/* THÔNG TIN LIÊN HỆ */}
        <Card className="border border-border">
          <CardHeader className="pb-2">
            <CardTitle className="flex items-center gap-2 text-sm">
              <Mail className="h-4 w-4" />
              THÔNG TIN LIÊN HỆ
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3 pt-0">
            <div className="flex items-center gap-2">
              <label className="text-xs text-muted w-[70px] shrink-0">Email</label>
              <div className="flex items-center gap-1 flex-1 min-w-0">
                <p className="text-sm text-foreground truncate">{displayEmail || "—"}</p>
                {displayEmail && (
                  <button
                    type="button"
                    onClick={() => copyToClipboard(displayEmail, "email")}
                    className="p-1 text-slate-400 hover:text-slate-600 transition-colors"
                    title="Sao chép email"
                    aria-label="Sao chép email"
                  >
                    <Copy className="h-3.5 w-3.5" />
                  </button>
                )}
              </div>
            </div>
            <div className="flex items-center gap-2">
              <label className="text-xs text-muted w-[70px] shrink-0">SĐT</label>
              <div className="flex items-center gap-1 flex-1 min-w-0">
                <p className="text-sm text-foreground truncate">{(card as any).phone || "Chưa cập nhật"}</p>
                {(card as any).phone && (
                  <button
                    type="button"
                    onClick={() => copyToClipboard((card as any).phone, "phone")}
                    className="p-1 text-slate-400 hover:text-slate-600 transition-colors"
                    title="Sao chép SĐT"
                    aria-label="Sao chép SĐT"
                  >
                    <Copy className="h-3.5 w-3.5" />
                  </button>
                )}
              </div>
            </div>
            <div className="flex items-center gap-2 text-xs text-muted">
              <label className="w-[70px] shrink-0">Mã hệ thống</label>
              <div className="flex items-center gap-2 flex-1 min-w-0">
                <span className="font-mono text-foreground truncate">Đơn #{card.applicationId.slice(0, 8)}</span>
                <button
                  type="button"
                  onClick={() => copyToClipboard(card.applicationId, "applicationId")}
                  className="p-0.5 text-slate-400 hover:text-slate-600 transition-colors"
                  title="Sao chép ID đơn"
                  aria-label="Sao chép ID đơn"
                >
                  <Copy className="h-3 w-3" />
                </button>
                <span className="text-slate-300">|</span>
                <span className="font-mono text-foreground truncate">UV #{card.candidateId.slice(0, 8)}</span>
                <button
                  type="button"
                  onClick={() => copyToClipboard(card.candidateId, "candidateId")}
                  className="p-0.5 text-slate-400 hover:text-slate-600 transition-colors"
                  title="Sao chép ID ứng viên"
                  aria-label="Sao chép ID ứng viên"
                >
                  <Copy className="h-3 w-3" />
                </button>
              </div>
            </div>
          </CardContent>
        </Card>

        {/* HỒ SƠ CV & ĐÁNH GIÁ AI */}
        <Card className="border border-border">
          <CardHeader className="pb-2">
            <CardTitle className="flex items-center gap-2 text-sm">
              <FileText className="h-4 w-4" />
              HỒ SƠ CV & ĐÁNH GIÁ AI
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3 pt-0">
            {!card.cvId ? (
              <div className="p-4 bg-slate-50 rounded-lg border border-slate-200">
                <div className="flex items-center gap-2 text-slate-600 mb-2">
                  <FileText className="h-4 w-4" />
                  <span className="text-sm">Chưa có CV đính kèm</span>
                </div>
                <div className="flex items-center gap-2 text-sm text-slate-500 mb-3">
                  <Star className="h-3.5 w-3.5" />
                  <span>Độ phù hợp AI: Chưa có điểm (Cần CV để chấm điểm)</span>
                </div>
                {!isReadOnly && (
                  <Button
                    variant="outline"
                    onClick={() => {
                      console.log("Upload CV for candidate:", card.candidateId);
                    }}
                    leftIcon={<Upload className="h-4 w-4" />}
                    className="w-full justify-center bg-white text-red-700 hover:bg-red-50 border-red-300"
                  >
                    + Tải lên CV cho ứng viên
                  </Button>
                )}
              </div>
            ) : (
              <div className="space-y-2">
                <div className="flex items-center gap-2">
                  <label className="text-xs text-muted w-[60px] shrink-0">CV ID</label>
                  <div className="flex items-center gap-1 flex-1 min-w-0">
                    <p className="text-sm font-medium font-mono text-foreground truncate">
                      {card.cvId?.slice(0, 12)}...
                    </p>
                    {card.cvId && (
                      <button
                        type="button"
                        onClick={() => copyToClipboard(card.cvId!, "cvId")}
                        className="p-1 text-slate-400 hover:text-slate-600 transition-colors"
                        title="Sao chép CV ID"
                        aria-label="Sao chép CV ID"
                      >
                        <Copy className="h-3.5 w-3.5" />
                      </button>
                    )}
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <label className="text-xs text-muted w-[60px] shrink-0">Độ phù hợp</label>
                  <p className="text-sm text-foreground">{formatMatchScore(card.matchScore)}</p>
                </div>
                <div className="flex gap-2">
                  <Button
                    variant="outline"
                    onClick={() => {
                      console.log("View CV for:", card.cvId);
                    }}
                    leftIcon={<FileText className="h-4 w-4" />}
                    className="flex-1 w-full justify-center bg-white text-red-700 hover:bg-red-50 border-red-300"
                  >
                    Xem CV chi tiết
                  </Button>
                  <Button
                    variant="outline"
                    onClick={() => {
                      console.log("Download CV for:", card.cvId);
                    }}
                    leftIcon={<Download className="h-4 w-4" />}
                    className="flex-1 w-full justify-center bg-white text-red-700 hover:bg-red-50 border-red-300"
                  >
                    Tải CV
                  </Button>
                </div>
              </div>
            )}
          </CardContent>
        </Card>

        {/* LỊCH SỬ & GHI CHÚ TUYỂN DỤNG */}
        <Card className="border border-border">
          <CardHeader className="pb-2">
            <CardTitle className="flex items-center gap-2 text-sm">
              <History className="h-4 w-4" />
              LỊCH SỬ & GHI CHÚ TUYỂN DỤNG
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3 pt-0">
            <div className="space-y-2 text-sm">
              <div className="flex items-start gap-2 text-slate-600">
                <Calendar className="h-3.5 w-3.5 shrink-0 mt-0.5 text-slate-400" />
                <div>
                  <p className="font-medium">{formatDate(card.appliedAt)}</p>
                  <p className="text-slate-500">Đã nộp đơn</p>
                </div>
              </div>
              {status === "REJECTED" && (
                <div className="flex items-start gap-2 text-slate-600">
                  <AlertCircle className="h-3.5 w-3.5 shrink-0 mt-0.5 text-rose-500" />
                  <div>
                    <p className="font-medium">Ngày chuyển trạng thái chưa có</p>
                    <p className="text-slate-500">Chuyển sang Không đạt (Bởi HR Account)</p>
                  </div>
                </div>
              )}
              {status === "HIRED" && (
                <div className="flex items-start gap-2 text-slate-600">
                  <CheckCircle className="h-3.5 w-3.5 shrink-0 mt-0.5 text-emerald-500" />
                  <div>
                    <p className="font-medium">Ngày chuyển trạng thái chưa có</p>
                    <p className="text-slate-500">Đã tuyển dụng</p>
                  </div>
                </div>
              )}
              {card.nextInterviewAt && (
                <div className="flex items-start gap-2 text-slate-600">
                  <Calendar className="h-3.5 w-3.5 shrink-0 mt-0.5 text-indigo-500" />
                  <div>
                    <p className="font-medium">{formatDate(card.nextInterviewAt)}</p>
                    <p className="text-slate-500">Lịch phỏng vấn</p>
                  </div>
                </div>
              )}
            </div>
            {!isReadOnly && (
              <div className="pt-2 border-t border-slate-100">
                <label className="text-xs text-muted block mb-1">Ghi chú nhanh của HR</label>
                <Input
                  placeholder="Nhập ghi chú..."
                  value={quickNote}
                  onChange={(e) => setQuickNote(e.target.value)}
                  className="h-8 text-sm"
                />
              </div>
            )}
          </CardContent>
        </Card>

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

        {/* VÒNG PHỎNG VẤN */}
        {(rounds && rounds.length > 0) && (
          <Card className="border border-border">
            <CardHeader className="pb-2">
              <CardTitle className="flex items-center gap-2 text-sm">
                <Clock className="h-4 w-4" />
                VÒNG PHỎNG VẤN ({rounds.length})
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-3 pt-0">
              {roundsLoading ? (
                <div className="flex items-center justify-center py-4">
                  <div className="animate-spin rounded-full h-6 w-6 border-b-2 border-primary" />
                </div>
              ) : (
                <div className="space-y-2">
                  {rounds.map((round) => (
                    <div
                      key={round.id}
                      className="p-3 rounded-lg border border-slate-200 bg-slate-50/50 hover:bg-slate-50 transition-colors cursor-pointer"
                      onClick={() => onSelectRoundDetail?.(round)}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="flex-1 min-w-0">
                          <div className="flex items-center gap-2 mb-1">
                            <span className="text-sm font-medium text-foreground">
                              Vòng {round.roundNo}: {round.name}
                            </span>
                            <Badge variant="outline" className={cn(
                              round.result === "PASS" && "bg-emerald-50 text-emerald-700 border-emerald-200",
                              round.result === "FAIL" && "bg-rose-50 text-rose-700 border-rose-200",
                              round.result === "PENDING" && "bg-amber-50 text-amber-700 border-amber-200"
                            )}>
                              {round.result === "PASS" && "Đậu"}
                              {round.result === "FAIL" && "Rớt"}
                              {round.result === "PENDING" && "Đang chờ"}
                            </Badge>
                          </div>
                          <div className="flex flex-wrap gap-3 text-xs text-muted">
                            {round.interviewerEmail && (
                              <span className="flex items-center gap-1">
                                <User className="h-3 w-3" />
                                {round.interviewerEmail}
                              </span>
                            )}
                            {round.scheduledAt && (
                              <span className="flex items-center gap-1">
                                <Calendar className="h-3 w-3" />
                                {new Date(round.scheduledAt).toLocaleDateString("vi-VN", {
                                  day: "2-digit", month: "2-digit", year: "numeric",
                                  hour: "2-digit", minute: "2-digit"
                                })}
                              </span>
                            )}
                            {round.score !== null && round.score !== undefined && (
                              <span className="flex items-center gap-1">
                                <Star className="h-3 w-3 text-amber-500" />
                                {round.score}%
                              </span>
                            )}
                          </div>
                          {round.note && (
                            <p className="text-xs text-slate-500 mt-1 line-clamp-1">{round.note}</p>
                          )}
                        </div>
                        <Info className="h-4 w-4 text-muted shrink-0" />
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </CardContent>
          </Card>
        )}
      </div>

      {/* Footer - Fixed action buttons (no duplicate close button) */}
      <div className="p-4 border-t border-border sticky bottom-0 bg-background/95 backdrop-blur-sm flex flex-col sm:flex-row gap-3 justify-end">
        <div className="flex flex-col sm:flex-row gap-2 w-full sm:w-auto">
          {/* Khôi phục hồ sơ - only for REJECTED/WITHDRAWN */}
          {(status === "REJECTED" || status === "WITHDRAWN") && !isReadOnly && (
            <Button
              variant="outline"
              onClick={() => onTransition("SUBMITTED")}
              leftIcon={<ArrowRight className="h-4 w-4" />}
              className="w-full sm:w-auto bg-white text-blue-700 hover:bg-blue-50 border-blue-300"
            >
              Khôi phục hồ sơ
            </Button>
          )}
          {/* Đặt lịch - for SCREENING/INTERVIEW */}
          {((status === "SCREENING" || status === "INTERVIEW") && !isReadOnly) && (
            <Button
              onClick={onScheduleInterview}
              leftIcon={<Calendar className="h-4 w-4" />}
              className="w-full sm:w-auto bg-red-700 text-white hover:bg-red-800 border-red-700"
            >
              Đặt lịch
            </Button>
          )}
          {/* Ghi kết quả PV - for INTERVIEW */}
          {(status === "INTERVIEW" && !isReadOnly && onRecordResult) && (
            <Button
              onClick={onRecordResult}
              leftIcon={<FileText className="h-4 w-4" />}
              className="w-full sm:w-auto bg-amber-700 text-white hover:bg-amber-800 border-amber-700"
            >
              Ghi kết quả PV
            </Button>
          )}
          {/* Gửi Offer - for OFFER */}
          {(status === "OFFER" && !isReadOnly && onSendOffer) && (
            <Button
              onClick={onSendOffer}
              leftIcon={<Briefcase className="h-4 w-4" />}
              className="w-full sm:w-auto bg-emerald-700 text-white hover:bg-emerald-800 border-emerald-700"
            >
              Gửi Offer
            </Button>
          )}
          {/* Chuyển bước - transition buttons based on availableTransitions - Red-brown color theme */}
          {!isReadOnly && availableTransitions.length > 0 && (
            <div className="flex flex-wrap gap-2 w-full sm:w-auto">
              {availableTransitions.map((newStatus) => {
                // Red-brown (đỏ nâu) theme for all transition buttons as requested
                // Using amber/rose/slate combinations for red-brown feel
                const transitionColors: Record<RecruitmentStatus, string> = {
                  SUBMITTED: "bg-amber-700 text-white border-amber-800 hover:bg-amber-800",
                  SCREENING: "bg-amber-700 text-white border-amber-800 hover:bg-amber-800",
                  INTERVIEW: "bg-rose-700 text-white border-rose-800 hover:bg-rose-800",
                  OFFER: "bg-rose-700 text-white border-rose-800 hover:bg-rose-800",
                  HIRED: "bg-amber-800 text-white border-amber-900 hover:bg-amber-900",
                  REJECTED: "bg-rose-800 text-white border-rose-900 hover:bg-rose-900",
                  WITHDRAWN: "bg-slate-700 text-white border-slate-800 hover:bg-slate-800",
                };
                return (
                  <Button
                    key={newStatus}
                    size="sm"
                    onClick={() => onTransition(newStatus)}
                    disabled={transitionMutation.isPending}
                    className={cn(transitionColors[newStatus], "whitespace-nowrap")}
                  >
                    {BOARD_COLUMN_LABELS[newStatus]}
                  </Button>
                );
              })}
            </div>
          )}
        </div>
      </div>
    </div>
  );

  // Render via portal to avoid z-index issues with dnd-kit's stacking context
  // Drawer: z-[40], Dialog: z-[50], Toast: [60]
  return createPortal(sidebarContent, document.body);
};