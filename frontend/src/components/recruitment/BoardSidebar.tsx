import React from "react";
import { createPortal } from "react-dom";
import { Link } from "react-router-dom";
import { X, User, Calendar, Star, FileText, CheckCircle, AlertCircle, Copy, Mail, History, Clock, Briefcase, Info, ExternalLink, Gift, Award, ClipboardCheck, Edit3, Film, Lock } from "lucide-react";
import { toast } from "sonner";
import { cn } from "../../utils/cn";
import { Card, CardHeader, CardTitle, CardContent } from "../ui/card";
import { Button } from "../common/Button";
import { Badge } from "../common/Badge";
import { resolveAssetUrl } from "../../api/client";
import type { BoardCard, RecruitmentStatus } from "../../api/endpoints/board.api";
import type { InterviewRoundSummary, RecruitmentReviewDetails } from "../../api/endpoints/recruitment.api";
import type { CandidateSearchItem } from "../../api/endpoints/candidates.api";
import { BOARD_COLUMN_LABELS, BOARD_COLUMN_COLORS } from "../../api/endpoints/board.api";
import { getRoundScoreMeta } from "../../features/hr-interviews/roundScoreUtils";

interface BoardSidebarProps {
  card: BoardCard;
  status: RecruitmentStatus;
  isOpen: boolean;
  onClose: () => void;
  isReadOnly?: boolean;
  jobTitle?: string;
  availableTransitions: RecruitmentStatus[];
  onTransition: (newStatus: RecruitmentStatus) => void;
  onScheduleInterview: () => void;
  transitionMutation: {
    isPending: boolean;
  };
  rounds?: InterviewRoundSummary[];
  roundsLoading?: boolean;
  reviewDetails?: RecruitmentReviewDetails | null;
  candidateProfile?: CandidateSearchItem | null;
  detailPath?: string;
  onViewCv?: () => void;
  onSelectRoundDetail?: (round: InterviewRoundSummary) => void;
  onEvaluateRound?: (round: InterviewRoundSummary) => void;
  onWatchRecording?: (round: InterviewRoundSummary) => void;
  onRecordResult?: () => void;
  onSendOffer?: () => void;
}

export const BoardSidebar: React.FC<BoardSidebarProps> = function BoardSidebar({
  card,
  status,
  isOpen,
  onClose,
  isReadOnly = false,
  jobTitle,
  availableTransitions,
  onTransition,
  onScheduleInterview,
  transitionMutation,
  rounds,
  roundsLoading,
  reviewDetails,
  candidateProfile,
  detailPath,
  onViewCv,
  onSelectRoundDetail,
  onEvaluateRound,
  onWatchRecording,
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
  const hasRealCardName = Boolean(
    card.candidateName &&
    card.candidateName !== "Không có tên" &&
    !isEmail(card.candidateName)
  );

  let displayName: string;
  let displayEmail: string;

  if (hasRealCardName) {
    displayName = card.candidateName;
    displayEmail =
      reviewDetails?.candidateEmail ||
      card.candidateEmail ||
      candidateProfile?.email ||
      "";
  } else if (candidateProfile?.fullName && !isEmail(candidateProfile.fullName)) {
    displayName = candidateProfile.fullName;
    displayEmail =
      reviewDetails?.candidateEmail ||
      candidateProfile.email ||
      (card.candidateName && isEmail(card.candidateName) ? card.candidateName : card.candidateEmail) ||
      "";
  } else if (card.candidateName && isEmail(card.candidateName)) {
    displayEmail = reviewDetails?.candidateEmail || card.candidateName;
    displayName = card.candidateEmail && !isEmail(card.candidateEmail)
      ? card.candidateEmail
      : deriveNameFromEmail(card.candidateName);
  } else {
    displayName = card.candidateName ?? "Ứng viên";
    displayEmail = reviewDetails?.candidateEmail || card.candidateEmail || "";
  }

  const displayPhone =
    candidateProfile?.phone ||
    (card as any).phone ||
    "";
  const displayHeadline = candidateProfile?.headline || candidateProfile?.title || "";
  const displayProgram = candidateProfile?.program || "";
  const displayLevel = candidateProfile?.level || "";
  const displayAvatar = candidateProfile?.avatarUrl ? resolveAssetUrl(candidateProfile.avatarUrl) : "";
  const displayPosition = jobTitle || (card as any).appliedPosition || "Tin tuyển dụng";
  const effectiveMatchScore = card.matchScore ?? (reviewDetails?.score !== undefined && reviewDetails?.score !== null ? reviewDetails.score : null);
  const candidateSkills = candidateProfile?.skills || [];

  // Copy to clipboard helper
  const copyToClipboard = (text: string, label: string) => {
    navigator.clipboard.writeText(text);
    toast.success(`Đã sao chép ${label}`);
  };

  const hasCv = Boolean(card.cvId || reviewDetails?.cvSnapshotUrl || reviewDetails?.recruitment?.cvId);
  const historyItems = reviewDetails?.history || [];
  const offer = reviewDetails?.offer;
  const coverLetter = reviewDetails?.coverLetter;

  const sidebarContent = (
    <div className="fixed right-0 top-0 z-[40] h-full w-full max-w-lg sm:max-w-xl lg:max-w-2xl bg-background shadow-xl border-l border-border animate-in slide-in-from-right flex flex-col">
      {/* Header - Compact with status badge */}
      <div className="flex items-start justify-between gap-3 p-4 border-b border-border sticky top-0 bg-background z-10">
        <div className="flex items-center gap-3 flex-1 min-w-0">
          {displayAvatar ? (
            <img
              src={displayAvatar}
              alt={displayName}
              className="h-11 w-11 rounded-full object-cover border border-slate-200 shrink-0"
            />
          ) : (
            <div className="h-11 w-11 rounded-full bg-primary/10 flex items-center justify-center shrink-0">
              <User className="h-5 w-5 text-primary" />
            </div>
          )}
          <div className="min-w-0 flex-1">
            <div className="flex items-center gap-2 flex-wrap">
              <h3 className="text-lg font-semibold text-foreground truncate">{displayName}</h3>
              {/* Status badge next to name */}
              <Badge className={cn("text-xs", BOARD_COLUMN_COLORS[status])} variant="outline">
                {BOARD_COLUMN_LABELS[status]}
              </Badge>
            </div>
            {displayHeadline && (
              <p className="text-xs font-medium text-slate-600 truncate mt-0.5">{displayHeadline}</p>
            )}
            <p className="text-xs text-muted truncate mt-0.5">
              Vị trí: {displayPosition} | Nộp: {formatDate(card.appliedAt)}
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
              THÔNG TIN LIÊN HỆ & HỒ SƠ
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-2.5 pt-0">
            <div className="flex items-center gap-2">
              <label className="text-xs text-muted w-[85px] shrink-0">Email</label>
              <div className="flex items-center gap-1 flex-1 min-w-0">
                <p className="text-sm text-foreground truncate">{displayEmail || "Chưa chia sẻ"}</p>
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
              <label className="text-xs text-muted w-[85px] shrink-0">SĐT</label>
              <div className="flex items-center gap-1 flex-1 min-w-0">
                <p className="text-sm text-foreground truncate">{displayPhone || "Chưa chia sẻ"}</p>
                {displayPhone && (
                  <button
                    type="button"
                    onClick={() => copyToClipboard(displayPhone, "SĐT")}
                    className="p-1 text-slate-400 hover:text-slate-600 transition-colors"
                    title="Sao chép SĐT"
                    aria-label="Sao chép SĐT"
                  >
                    <Copy className="h-3.5 w-3.5" />
                  </button>
                )}
              </div>
            </div>
            {(displayProgram || displayLevel) && (
              <div className="flex items-center gap-2">
                <label className="text-xs text-muted w-[85px] shrink-0">Chương trình</label>
                <div className="flex items-center gap-1.5 flex-wrap text-xs">
                  {displayProgram && (
                    <Badge variant="outline" className="bg-slate-50 text-slate-700 border-slate-200">
                      {displayProgram}
                    </Badge>
                  )}
                  {displayLevel && (
                    <Badge variant="outline" className="bg-indigo-50 text-indigo-700 border-indigo-200">
                      {displayLevel}
                    </Badge>
                  )}
                </div>
              </div>
            )}
            <div className="flex items-center gap-2 text-xs text-muted">
              <label className="w-[85px] shrink-0">Mã hệ thống</label>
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
            {candidateSkills.length > 0 && (
              <div className="pt-2 border-t border-slate-100">
                <div className="flex items-center gap-1.5 text-xs text-muted mb-1.5">
                  <Award className="h-3.5 w-3.5" />
                  <span>Kỹ năng ({candidateSkills.length})</span>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {candidateSkills.slice(0, 10).map((skill, idx) => (
                    <span
                      key={`${skill.name}-${idx}`}
                      className={cn(
                        "inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-medium border",
                        skill.verified
                          ? "bg-emerald-50 text-emerald-700 border-emerald-200"
                          : "bg-slate-50 text-slate-700 border-slate-200"
                      )}
                    >
                      {skill.name}
                      {skill.score > 0 && <span className="opacity-75">({skill.score})</span>}
                    </span>
                  ))}
                </div>
              </div>
            )}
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
            <div className="flex items-center justify-between gap-2 p-2.5 rounded-lg bg-slate-50 border border-slate-200">
              <span className="text-xs font-medium text-slate-600">Độ phù hợp AI</span>
              <span className={cn(
                "text-xs font-semibold px-2.5 py-0.5 rounded-full border",
                effectiveMatchScore === null || effectiveMatchScore === undefined
                  ? "bg-slate-100 text-slate-500 border-slate-200"
                  : effectiveMatchScore >= 80
                  ? "bg-emerald-50 text-emerald-700 border-emerald-200"
                  : effectiveMatchScore >= 60
                  ? "bg-amber-50 text-amber-700 border-amber-200"
                  : "bg-rose-50 text-rose-700 border-rose-200"
              )}>
                {formatMatchScore(effectiveMatchScore)}
              </span>
            </div>

            {!hasCv ? (
              <div className="p-3 bg-slate-50 rounded-lg border border-slate-200 text-xs text-slate-500 flex items-center gap-2">
                <FileText className="h-4 w-4 shrink-0 text-slate-400" />
                <span>Ứng viên chưa đính kèm CV cho đơn này</span>
              </div>
            ) : (
              <div className="space-y-2">
                {card.cvId && (
                  <div className="flex items-center gap-2">
                    <label className="text-xs text-muted w-[60px] shrink-0">CV ID</label>
                    <div className="flex items-center gap-1 flex-1 min-w-0">
                      <p className="text-xs font-medium font-mono text-foreground truncate">
                        {card.cvId.slice(0, 12)}...
                      </p>
                      <button
                        type="button"
                        onClick={() => copyToClipboard(card.cvId!, "CV ID")}
                        className="p-1 text-slate-400 hover:text-slate-600 transition-colors"
                        title="Sao chép CV ID"
                        aria-label="Sao chép CV ID"
                      >
                        <Copy className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                )}
                <div className="flex gap-2">
                  <Button
                    variant="outline"
                    onClick={() => onViewCv?.()}
                    leftIcon={<FileText className="h-4 w-4" />}
                    className="flex-1 w-full justify-center bg-white text-red-700 hover:bg-red-50 border-red-300"
                  >
                    Xem CV đính kèm
                  </Button>
                  {detailPath && (
                    <Link
                      to={detailPath}
                      className="inline-flex items-center justify-center gap-1.5 px-3 py-2 text-xs font-medium rounded-lg border border-slate-200 bg-white text-slate-700 hover:bg-slate-50 transition-colors shrink-0"
                    >
                      <ExternalLink className="h-3.5 w-3.5" />
                      Chi tiết đơn
                    </Link>
                  )}
                </div>
              </div>
            )}

            {coverLetter && (
              <div className="pt-2 border-t border-slate-100">
                <p className="text-xs font-medium text-slate-500 mb-1">Thư giới thiệu</p>
                <p className="text-xs text-slate-700 bg-slate-50 p-2.5 rounded-lg border border-slate-200 whitespace-pre-line line-clamp-4">
                  {coverLetter}
                </p>
              </div>
            )}
          </CardContent>
        </Card>

        {/* THÔNG TIN OFFER (nếu có) */}
        {offer && (
          <Card className="border border-emerald-200 bg-emerald-50/30">
            <CardHeader className="pb-2">
              <CardTitle className="flex items-center justify-between gap-2 text-sm text-emerald-800">
                <span className="flex items-center gap-2">
                  <Gift className="h-4 w-4" />
                  THÔNG TIN OFFER
                </span>
                <Badge variant="outline" className="text-[11px] bg-white border-emerald-200 text-emerald-700">
                  {offer.status}
                </Badge>
              </CardTitle>
            </CardHeader>
            <CardContent className="space-y-1.5 pt-0 text-xs text-slate-700">
              <div className="flex justify-between">
                <span className="text-slate-500">Vị trí:</span>
                <span className="font-medium">{offer.position}</span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-500">Mức lương:</span>
                <span className="font-semibold text-emerald-700">
                  {offer.salary?.toLocaleString("vi-VN")} VNĐ
                </span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-500">Ngày bắt đầu:</span>
                <span>{formatDate(offer.startDate)}</span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-500">Hạn phản hồi:</span>
                <span>{formatDate(offer.responseDeadline)}</span>
              </div>
            </CardContent>
          </Card>
        )}

        {/* LỊCH SỬ TUYỂN DỤNG */}
        <Card className="border border-border">
          <CardHeader className="pb-2">
            <CardTitle className="flex items-center gap-2 text-sm">
              <History className="h-4 w-4" />
              LỊCH SỬ TUYỂN DỤNG
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-3 pt-0">
            <div className="space-y-2.5 text-xs">
              <div className="flex items-start gap-2 text-slate-600">
                <Calendar className="h-3.5 w-3.5 shrink-0 mt-0.5 text-slate-400" />
                <div>
                  <p className="font-medium text-slate-800">{formatDate(card.appliedAt)}</p>
                  <p className="text-slate-500">Ứng viên đã nộp đơn</p>
                </div>
              </div>
              {card.nextInterviewAt && (
                <div className="flex items-start gap-2 text-slate-600">
                  <Calendar className="h-3.5 w-3.5 shrink-0 mt-0.5 text-indigo-500" />
                  <div>
                    <p className="font-medium text-indigo-700">{formatDate(card.nextInterviewAt)}</p>
                    <p className="text-slate-500">Lịch phỏng vấn tiếp theo</p>
                  </div>
                </div>
              )}
              {historyItems.map((item) => (
                <div key={item.id} className="flex items-start gap-2 text-slate-600 pt-1.5 border-t border-slate-100">
                  <CheckCircle className="h-3.5 w-3.5 shrink-0 mt-0.5 text-slate-400" />
                  <div className="min-w-0 flex-1">
                    <p className="font-medium text-slate-800">
                      {BOARD_COLUMN_LABELS[item.fromStatus] || item.fromStatus} → {BOARD_COLUMN_LABELS[item.toStatus] || item.toStatus}
                    </p>
                    <p className="text-slate-400">{formatDate(item.createdAt)}</p>
                    {item.note && <p className="text-slate-500 mt-0.5 italic">{item.note}</p>}
                  </div>
                </div>
              ))}
            </div>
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
                  {rounds.map((round) => {
                    const scoreMeta = getRoundScoreMeta({
                      result: round.result,
                      score: round.score,
                      scoreEditCount: round.scoreEditCount,
                      maxScoreEdits: round.maxScoreEdits,
                      scoreLocked: round.scoreLocked,
                      recruitmentStatus: status,
                    });
                    const isScored = scoreMeta.isScored;
                    const hasRecording =
                      (round.schedule as { recordingStatus?: string } | null | undefined)
                        ?.recordingStatus === "READY";
                    return (
                    <div
                      key={round.id}
                      className="p-3 rounded-lg border border-slate-200 bg-slate-50/50 hover:bg-slate-50 transition-colors cursor-pointer"
                      onClick={() => onSelectRoundDetail?.(round)}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="flex-1 min-w-0">
                          <div className="flex flex-wrap items-center gap-2 mb-1">
                            <span className="text-sm font-medium text-foreground">
                              Vòng {round.roundNo}: {round.name}
                            </span>
                            <Badge variant="outline" className={cn(
                              round.result === "PASS" && "bg-emerald-50 text-emerald-700 border-emerald-200",
                              round.result === "FAIL" && "bg-rose-50 text-rose-700 border-rose-200",
                              round.result === "PENDING" && "bg-amber-50 text-amber-700 border-amber-200"
                            )}>
                              {round.result === "PASS" && "Đạt (PASS)"}
                              {round.result === "FAIL" && "Không đạt (FAIL)"}
                              {round.result === "PENDING" && "Đang chờ"}
                            </Badge>
                            {round.score !== null && round.score !== undefined && (
                              <Badge variant="outline" className="bg-amber-50 text-amber-700 border-amber-200">
                                <Star className="h-3 w-3 mr-1 text-amber-500" />
                                {round.score}/100
                              </Badge>
                            )}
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
                          </div>
                          {round.note && (
                            <p className="text-xs text-slate-500 mt-1 line-clamp-1">{round.note}</p>
                          )}
                          <div className="flex flex-wrap items-center gap-2 mt-2 pt-2 border-t border-slate-200/70">
                            {onEvaluateRound && (
                              !isScored ? (
                                <Button
                                  type="button"
                                  size="sm"
                                  variant="primary"
                                  leftIcon={<ClipboardCheck className="h-3.5 w-3.5" />}
                                  onClick={(e) => {
                                    e.stopPropagation();
                                    onEvaluateRound(round);
                                  }}
                                >
                                  Chấm điểm
                                </Button>
                              ) : scoreMeta.isLocked ? (
                                <Button
                                  type="button"
                                  size="sm"
                                  variant="outline"
                                  disabled
                                  leftIcon={<Lock className="h-3.5 w-3.5" />}
                                  onClick={(e) => e.stopPropagation()}
                                >
                                  Đã khóa sửa điểm
                                </Button>
                              ) : (
                                <Button
                                  type="button"
                                  size="sm"
                                  variant="outline"
                                  leftIcon={<Edit3 className="h-3.5 w-3.5" />}
                                  onClick={(e) => {
                                    e.stopPropagation();
                                    onEvaluateRound(round);
                                  }}
                                >
                                  Sửa điểm ({scoreMeta.editCount}/{scoreMeta.maxEdits})
                                </Button>
                              )
                            )}
                            {hasRecording && onWatchRecording && (
                              <Button
                                type="button"
                                size="sm"
                                variant="outline"
                                leftIcon={<Film className="h-3.5 w-3.5" />}
                                onClick={(e) => {
                                  e.stopPropagation();
                                  onWatchRecording(round);
                                }}
                              >
                                Xem lại video
                              </Button>
                            )}
                          </div>
                        </div>
                        <Info className="h-4 w-4 text-muted shrink-0" />
                      </div>
                    </div>
                  );
                  })}
                </div>
              )}
            </CardContent>
          </Card>
        )}
      </div>

      {/* Footer - Fixed action buttons (no duplicate close button) */}
      <div className="p-4 border-t border-border sticky bottom-0 bg-background/95 backdrop-blur-sm flex flex-col sm:flex-row gap-3 justify-end">
        <div className="flex flex-col sm:flex-row gap-2 w-full sm:w-auto">
          {/* Terminal status note - REJECTED/HIRED/WITHDRAWN cannot transition */}
          {(status === "REJECTED" || status === "WITHDRAWN" || status === "HIRED") && !isReadOnly && (
            <span className="text-xs text-muted self-center mr-auto">
              Trạng thái kết thúc ({BOARD_COLUMN_LABELS[status]})
            </span>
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
          {/* Gửi Offer - for INTERVIEW (or OFFER if no offer sent yet) */}
          {((status === "INTERVIEW" || (status === "OFFER" && !offer)) && !isReadOnly && onSendOffer) && (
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