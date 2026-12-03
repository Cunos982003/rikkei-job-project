import React from "react";
import { Clock, User, FileText, Star } from "lucide-react";
import { Badge } from "../common/Badge";
import { Card, CardContent } from "../ui/card";
import { cn } from "../../utils/cn";
import type { BoardCard, RecruitmentStatus } from "../../api/endpoints/board.api";
import { BOARD_COLUMN_LABELS, BOARD_COLUMN_COLORS } from "../../api/endpoints/board.api";

interface KanbanCardProps {
  card: BoardCard;
  status: RecruitmentStatus;
  isReadOnly?: boolean;
  onClick: (card: BoardCard) => void;
  isDragging?: boolean;
}

export const KanbanCard: React.FC<KanbanCardProps> = ({
  card,
  status,
  isReadOnly = false,
  onClick,
  isDragging = false,
}) => {
  // Format date for display
  const formatDate = (dateString: string | null | undefined): string => {
    if (!dateString) return "—";
    try {
      const date = new Date(dateString);
      return date.toLocaleDateString("vi-VN", {
        day: "2-digit",
        month: "2-digit",
        hour: "2-digit",
        minute: "2-digit",
      });
    } catch {
      return "—";
    }
  };

  // Format match score
  const formatMatchScore = (score: number | null): string => {
    if (score === null || score === undefined) return "N/A";
    return `${score}%`;
  };

  // Get match score color
  const getMatchScoreVariant = (score: number | null): "verified" | "self" | "warning" | "danger" | "default" => {
    if (score === null || score === undefined) return "default";
    if (score >= 80) return "verified";
    if (score >= 60) return "self";
    if (score >= 40) return "warning";
    return "danger";
  };

  return (
    <Card
      hoverable={!isReadOnly && !isDragging}
      className={cn(
        "cursor-pointer transition-all duration-200",
        isDragging && "opacity-50 rotate-1 shadow-lg ring-2 ring-primary",
        isReadOnly && "cursor-default"
      )}
      onClick={() => !isDragging && onClick(card)}
    >
      <CardContent className="p-4 space-y-3">
        {/* Header: Candidate name and match score */}
        <div className="flex items-start justify-between gap-2">
          <div className="flex-1 min-w-0">
            <div className="flex items-center gap-1.5">
              <User className="h-4 w-4 text-muted shrink-0" />
              <span className="font-medium text-foreground truncate">{card.candidateName}</span>
            </div>
            <div className="flex items-center gap-1.5 mt-1 text-xs text-muted">
              <FileText className="h-3 w-3 shrink-0" />
              <span className="truncate">ID: {card.applicationId.slice(0, 8)}...</span>
            </div>
          </div>
          <Badge
            variant={getMatchScoreVariant(card.matchScore)}
            size="sm"
            showIcon={card.matchScore !== null && card.matchScore !== undefined}
          >
            {formatMatchScore(card.matchScore)}
          </Badge>
        </div>

        {/* Applied date */}
        <div className="flex items-center gap-1.5 text-xs text-muted">
          <Clock className="h-3 w-3 shrink-0" />
          <span>Nộp: {formatDate(card.appliedAt)}</span>
        </div>

        {/* Next interview */}
        {card.nextInterviewAt && (
          <div className="flex items-center gap-1.5 text-xs text-info bg-info/5 rounded-lg px-2 py-1.5">
            <Star className="h-3 w-3 shrink-0" />
            <span>
              Lịch phỏng vấn: {formatDate(card.nextInterviewAt)}
            </span>
          </div>
        )}

        {/* Status badge */}
        <div className="pt-1 border-t border-border-subtle">
          <Badge
            variant="outline"
            size="sm"
            className={cn("w-full justify-center", BOARD_COLUMN_COLORS[status])}
          >
            {BOARD_COLUMN_LABELS[status]}
          </Badge>
        </div>
      </CardContent>
    </Card>
  );
};