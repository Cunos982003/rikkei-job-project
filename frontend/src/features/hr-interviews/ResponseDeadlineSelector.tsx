import { Clock } from "lucide-react";
import { Input } from "@/components/common/Input";
import type { ResponseDeadlineMode } from "./interviewCalendarUtils";

interface ResponseDeadlineSelectorProps {
  mode: ResponseDeadlineMode;
  customValue: string;
  minDateTime: string;
  onModeChange: (mode: ResponseDeadlineMode) => void;
  onCustomValueChange: (val: string) => void;
}

const DEADLINE_OPTIONS: { value: ResponseDeadlineMode; label: string }[] = [
  { value: "NONE", label: "Theo giờ bắt đầu từng khung (Mặc định)" },
  { value: "12H", label: "Trong 12 giờ" },
  { value: "24H", label: "Trong 24 giờ" },
  { value: "48H", label: "Trong 48 giờ" },
  { value: "CUSTOM", label: "Tùy chỉnh ngày giờ" },
];

export function ResponseDeadlineSelector({
  mode,
  customValue,
  minDateTime,
  onModeChange,
  onCustomValueChange,
}: ResponseDeadlineSelectorProps) {
  return (
    <div className="space-y-2 rounded-xl border border-border bg-slate-50/70 p-3 text-xs">
      <div className="flex items-center gap-1.5 font-semibold text-foreground">
        <Clock className="h-3.5 w-3.5 text-primary shrink-0" />
        <span>Thời hạn ứng viên chọn khung giờ</span>
      </div>

      <div className="flex flex-wrap gap-1.5">
        {DEADLINE_OPTIONS.map((opt) => {
          const active = mode === opt.value;
          return (
            <button
              key={opt.value}
              type="button"
              onClick={() => onModeChange(opt.value)}
              className={`px-2.5 py-1.5 rounded-lg border text-[11px] font-medium transition-colors cursor-pointer ${
                active
                  ? "bg-primary text-white border-primary"
                  : "bg-surface text-foreground border-border hover:border-primary/40"
              }`}
            >
              {opt.label}
            </button>
          );
        })}
      </div>

      {mode === "CUSTOM" && (
        <div className="pt-1 max-w-xs">
          <Input
            label="Chọn thời hạn cụ thể *"
            type="datetime-local"
            min={minDateTime}
            value={customValue}
            onChange={(e) => onCustomValueChange(e.target.value)}
            required
          />
        </div>
      )}

      <p className="text-[11px] text-muted leading-relaxed">
        Mỗi khung giờ sẽ tự quá hạn khi qua giờ bắt đầu (hoặc sớm hơn nếu qua hạn phản hồi bạn chọn). Quá hạn 3 lần đơn ứng tuyển sẽ tự động bị đánh rớt.
      </p>
    </div>
  );
}
