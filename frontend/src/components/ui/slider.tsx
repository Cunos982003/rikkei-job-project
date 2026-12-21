import { forwardRef, useRef, useState, useCallback, useEffect, useMemo } from "react";
import { cn } from "../../utils/cn";

export interface SliderProps {
  className?: string;
  min?: number;
  max?: number;
  step?: number;
  value?: number | number[];
  onValueChange?: (value: number | number[]) => void;
  disabled?: boolean;
}

export const Slider = forwardRef<HTMLDivElement, SliderProps>(
  ({ className, min = 0, max = 100, step = 1, value = 0, onValueChange, disabled = false }, ref) => {
    const isRange = Array.isArray(value);
    const values = useMemo(
      () => (isRange ? [value[0] ?? min, value[1] ?? max] : [value]),
      [isRange, value, min, max]
    );
    const trackRef = useRef<HTMLDivElement>(null);
    const [activeThumb, setActiveThumb] = useState<0 | 1 | null>(null);

    const clampAndSnap = useCallback(
      (raw: number) => {
        const clamped = Math.max(min, Math.min(max, raw));
        const snapped = Math.round((clamped - min) / step) * step + min;
        return Math.max(min, Math.min(max, snapped));
      },
      [min, max, step]
    );

    const valueFromClientX = useCallback(
      (clientX: number) => {
        const rect = trackRef.current?.getBoundingClientRect();
        if (!rect || rect.width <= 0) return min;
        const ratio = Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
        return clampAndSnap(min + ratio * (max - min));
      },
      [min, max, clampAndSnap]
    );

    const updateThumb = useCallback(
      (index: 0 | 1, nextVal: number) => {
        if (!isRange) {
          onValueChange?.(nextVal);
          return;
        }
        const next = [...values];
        if (index === 0) {
          next[0] = Math.min(nextVal, next[1]);
        } else {
          next[1] = Math.max(nextVal, next[0]);
        }
        onValueChange?.(next);
      },
      [isRange, values, onValueChange]
    );

    useEffect(() => {
      if (activeThumb === null) return;
      const handleMove = (e: PointerEvent) => {
        const nextVal = valueFromClientX(e.clientX);
        updateThumb(activeThumb, nextVal);
      };
      const handleUp = () => {
        setActiveThumb(null);
      };
      window.addEventListener("pointermove", handleMove);
      window.addEventListener("pointerup", handleUp);
      return () => {
        window.removeEventListener("pointermove", handleMove);
        window.removeEventListener("pointerup", handleUp);
      };
    }, [activeThumb, valueFromClientX, updateThumb]);

    const handleTrackPointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
      if (disabled) return;
      const clickedVal = valueFromClientX(e.clientX);
      if (!isRange) {
        setActiveThumb(0);
        updateThumb(0, clickedVal);
        return;
      }
      const dist0 = Math.abs(clickedVal - values[0]);
      const dist1 = Math.abs(clickedVal - values[1]);
      const chosen: 0 | 1 = dist0 <= dist1 ? 0 : 1;
      setActiveThumb(chosen);
      updateThumb(chosen, clickedVal);
    };

    const getPercentage = (val: number) =>
      max === min ? 0 : ((val - min) / (max - min)) * 100;
    const percentages = values.map(getPercentage);

    const setRefs = (node: HTMLDivElement | null) => {
      trackRef.current = node;
      if (typeof ref === "function") {
        ref(node);
      } else if (ref) {
        ref.current = node;
      }
    };

    return (
      <div
        ref={setRefs}
        onPointerDown={handleTrackPointerDown}
        className={cn(
          "relative w-full h-6 flex items-center select-none touch-none",
          disabled ? "opacity-50 cursor-not-allowed" : "cursor-pointer",
          className
        )}
      >
        {/* Track */}
        <div
          className="relative w-full h-1.5 rounded-full bg-slate-200"
          aria-hidden="true"
        >
          <div
            className="absolute h-full rounded-full bg-primary transition-[left,width] duration-75"
            style={{
              left: isRange ? `${Math.min(percentages[0], percentages[1])}%` : "0%",
              width: isRange
                ? `${Math.abs(percentages[1] - percentages[0])}%`
                : `${percentages[0]}%`,
            }}
          />
        </div>

        {/* Thumbs */}
        {values.map((val, index) => {
          const pct = percentages[index];
          const overlapPriority =
            isRange && values[0] === values[1]
              ? values[0] >= max
                ? index === 0
                  ? 25
                  : 10
                : index === 1
                ? 25
                : 10
              : index + 10;

          return (
            <div
              key={`thumb-${index}`}
              role="slider"
              tabIndex={disabled ? -1 : 0}
              aria-label={isRange ? (index === 0 ? "Độ phù hợp tối thiểu" : "Độ phù hợp tối đa") : "Giá trị"}
              aria-valuenow={val}
              aria-valuemin={min}
              aria-valuemax={max}
              aria-disabled={disabled}
              onPointerDown={(e) => {
                if (disabled) return;
                e.stopPropagation();
                setActiveThumb(index as 0 | 1);
              }}
              onKeyDown={(e) => {
                if (disabled) return;
                if (e.key === "ArrowLeft" || e.key === "ArrowDown") {
                  e.preventDefault();
                  updateThumb(index as 0 | 1, clampAndSnap(val - step));
                } else if (e.key === "ArrowRight" || e.key === "ArrowUp") {
                  e.preventDefault();
                  updateThumb(index as 0 | 1, clampAndSnap(val + step));
                }
              }}
              className={cn(
                "absolute top-1/2 -translate-y-1/2 w-4 h-4 rounded-full bg-white border-2 border-primary shadow-md transition-transform focus:outline-none focus:ring-2 focus:ring-primary/30",
                activeThumb === index && "scale-115 ring-2 ring-primary/30",
                !disabled && "hover:scale-110 cursor-grab active:cursor-grabbing"
              )}
              style={{
                left: `calc(${pct}% - ${(pct / 100) * 16}px)`,
                zIndex: activeThumb === index ? 30 : overlapPriority,
              }}
            />
          );
        })}
      </div>
    );
  }
);
Slider.displayName = "Slider";
