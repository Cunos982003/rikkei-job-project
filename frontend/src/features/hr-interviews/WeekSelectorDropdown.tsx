import { useEffect, useMemo, useRef, useState } from "react";
import { ChevronDown } from "lucide-react";
import {
  formatWeekRangeLabel,
  generateWeekOptions,
  getMonday,
  toDayKey,
} from "./interviewCalendarUtils";

interface WeekSelectorDropdownProps {
  weekStart: Date;
  weekEnd: Date;
  onSelectWeek: (monday: Date) => void;
}

export function WeekSelectorDropdown({
  weekStart,
  weekEnd,
  onSelectWeek,
}: WeekSelectorDropdownProps) {
  const [isOpen, setIsOpen] = useState(false);
  const [currentMonday] = useState(() => getMonday(new Date()));
  const containerRef = useRef<HTMLDivElement>(null);
  const activeOptionRef = useRef<HTMLButtonElement>(null);

  const selectedKey = toDayKey(weekStart);
  const triggerLabel = formatWeekRangeLabel(weekStart, weekEnd, false);

  const weekOptions = useMemo(
    () => generateWeekOptions(currentMonday, weekStart),
    [currentMonday, weekStart]
  );

  // Close on outside click or Escape
  useEffect(() => {
    if (!isOpen) return;
    const handleMouseDown = (event: MouseEvent) => {
      if (
        containerRef.current &&
        !containerRef.current.contains(event.target as Node)
      ) {
        setIsOpen(false);
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setIsOpen(false);
      }
    };
    document.addEventListener("mousedown", handleMouseDown);
    window.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handleMouseDown);
      window.removeEventListener("keydown", handleKeyDown);
    };
  }, [isOpen]);

  // Keep active week scrolled into view when opening dropdown
  useEffect(() => {
    if (isOpen && activeOptionRef.current) {
      activeOptionRef.current.scrollIntoView({ block: "nearest" });
    }
  }, [isOpen]);

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={() => setIsOpen((prev) => !prev)}
        aria-haspopup="listbox"
        aria-expanded={isOpen}
        aria-label="Chọn tuần"
        className={`inline-flex items-center justify-between gap-2.5 px-3 py-1.5 rounded-xl border text-xs sm:text-[13px] font-medium transition-colors cursor-pointer whitespace-nowrap min-w-[205px] ${
          isOpen
            ? "bg-[#1b1e25] border-[#eb684b]/70 text-white ring-2 ring-[#eb684b]/20"
            : "bg-[#0f1115] hover:bg-[#1b1e25] border-white/15 hover:border-white/25 text-slate-100"
        }`}
      >
        <span className="tabular-nums">{triggerLabel}</span>
        <ChevronDown
          className={`h-3.5 w-3.5 text-slate-400 shrink-0 transition-transform duration-150 ${
            isOpen ? "rotate-180 text-[#eb684b]" : ""
          }`}
        />
      </button>

      {isOpen && (
        <div
          role="listbox"
          aria-label="Danh sách tuần"
          className="absolute left-0 top-full mt-1.5 min-w-full w-64 sm:w-72 rounded-2xl bg-[#16181d] border border-white/15 shadow-2xl p-1.5 z-50"
        >
          <div className="max-h-80 overflow-y-auto space-y-0.5 pr-0.5">
            {weekOptions.map((option) => {
              const isSelected = option.key === selectedKey;
              return (
                <button
                  key={option.key}
                  ref={isSelected ? activeOptionRef : undefined}
                  type="button"
                  role="option"
                  aria-selected={isSelected}
                  onClick={() => {
                    onSelectWeek(option.monday);
                    setIsOpen(false);
                  }}
                  className={`w-full px-3 py-2 rounded-xl text-left text-xs sm:text-[13px] transition-colors cursor-pointer whitespace-nowrap tabular-nums ${
                    isSelected
                      ? "bg-[#eb684b]/15 text-[#f38d76] font-semibold"
                      : "text-slate-200 hover:bg-white/[0.06] font-normal"
                  }`}
                >
                  {option.label}
                </button>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
