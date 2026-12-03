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
            ? "bg-surface border-primary/70 text-foreground ring-2 ring-primary/20"
            : "bg-background hover:bg-surface border-border hover:border-primary/40 text-foreground"
        }`}
      >
        <span className="tabular-nums">{triggerLabel}</span>
        <ChevronDown
          className={`h-3.5 w-3.5 text-muted shrink-0 transition-transform duration-150 ${
            isOpen ? "rotate-180 text-primary" : ""
          }`}
        />
      </button>

      {isOpen && (
        <div
          role="listbox"
          aria-label="Danh sách tuần"
          className="absolute left-0 top-full mt-1.5 min-w-full w-64 sm:w-72 rounded-2xl bg-surface border border-border shadow-xl p-1.5 z-50"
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
                      ? "bg-primary/10 text-primary font-semibold"
                      : "text-foreground hover:bg-background font-normal"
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
