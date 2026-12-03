import { forwardRef } from "react";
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
    const values = isRange ? value : [value];

    const getPercentage = (val: number) => ((val - min) / (max - min)) * 100;
    const percentages = values.map(getPercentage);

    const handleChange = (index: 0 | 1, newVal: number) => {
      const newValues = [...values];
      newValues[index] = Math.max(min, Math.min(max, newVal));
      if (isRange) {
        newValues.sort((a, b) => a - b);
        onValueChange?.(newValues);
      } else {
        onValueChange?.(newValues[0]);
      }
    };

    return (
      <div
        ref={ref}
        className={cn("relative w-full h-6", className)}
        role="slider"
        aria-valuemin={min}
        aria-valuemax={max}
        aria-disabled={disabled}
      >
        {/* Track */}
        <div
          className="absolute top-1/2 left-0 right-0 h-1 -translate-y-1/2 rounded-full bg-slate-200"
          aria-hidden="true"
        >
          {isRange && (
            <div
              className="absolute h-full rounded-full bg-primary"
              style={{
                left: `${Math.min(percentages[0], percentages[1])}%`,
                width: `${Math.abs(percentages[1] - percentages[0])}%`,
              }}
            />
          )}
        </div>

        {/* Thumbs */}
        {values.map((_val, index) => (
          <input
            key={index}
            type="range"
            min={min}
            max={max}
            step={step}
            value={values[index]}
            disabled={disabled}
            className="absolute top-1/2 w-full h-6 -translate-y-1/2 appearance-none bg-transparent pointer-events-none cursor-pointer focus:outline-none"
            onChange={(e) => handleChange(index as 0 | 1, Number(e.target.value))}
            style={{
              left: "0",
              zIndex: isRange ? index + 1 : 1,
            }}
            aria-valuenow={values[index]}
            aria-valuemin={min}
            aria-valuemax={max}
            aria-disabled={disabled}
          />
        ))}

        {/* Visual thumbs */}
        {values.map((_val, index) => (
          <div
            key={`thumb-${index}`}
            className={cn(
              "absolute top-1/2 -translate-y-1/2 w-4 h-4 rounded-full bg-white border-2 border-primary shadow-md transition-all duration-100 pointer-events-none",
              disabled && "opacity-50 cursor-not-allowed"
            )}
            style={{
              left: `calc(${percentages[index]}% - 8px)`,
              zIndex: isRange ? index + 2 : 2,
            }}
            aria-hidden="true"
          />
        ))}
      </div>
    );
  }
);

Slider.displayName = "Slider";