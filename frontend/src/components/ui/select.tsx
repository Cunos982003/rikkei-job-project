import React, { useState, useRef, useEffect, forwardRef } from "react";
import { ChevronDown, ChevronUp, Check } from "lucide-react";
import { cn } from "../../utils/cn";
import { Portal } from "./portal";

export interface SelectProps extends React.HTMLAttributes<HTMLDivElement> {
  value?: string;
  onValueChange?: (value: string) => void;
  children: React.ReactNode;
  disabled?: boolean;
  placeholder?: string;
  displayValue?: string; // Custom value to display in trigger (e.g., job title instead of UUID)
}

export const Select = forwardRef<HTMLDivElement, SelectProps>(
  ({ value, onValueChange, children, disabled = false, placeholder, displayValue, className, ...props }, ref) => {
    const [isOpen, setIsOpen] = useState(false);
    const triggerRef = useRef<HTMLButtonElement>(null);
    const contentRef = useRef<HTMLDivElement>(null);

    useEffect(() => {
      const handleClickOutside = (event: MouseEvent) => {
        if (
          contentRef.current &&
          !contentRef.current.contains(event.target as Node) &&
          triggerRef.current &&
          !triggerRef.current.contains(event.target as Node)
        ) {
          setIsOpen(false);
        }
      };

      if (isOpen) {
        document.addEventListener("mousedown", handleClickOutside);
      }
      return () => document.removeEventListener("mousedown", handleClickOutside);
    }, [isOpen]);

    // Use displayValue if provided, otherwise fall back to value or placeholder
    const triggerDisplayValue = displayValue ?? value ?? placeholder ?? "Chọn...";

    return (
      <div ref={ref} className={cn("relative inline-block w-full", className)} {...props}>
        <button
          ref={triggerRef}
          type="button"
          disabled={disabled}
          onClick={() => !disabled && setIsOpen(!isOpen)}
          className={cn(
            "w-full flex items-center justify-between px-3 py-2 text-sm rounded-lg border bg-surface text-foreground",
            "border-border focus:outline-none focus:ring-2 focus:ring-primary/20",
            "disabled:opacity-50 disabled:cursor-not-allowed",
            "hover:border-slate-300",
            "transition-colors"
          )}
          aria-haspopup="listbox"
          aria-expanded={isOpen}
        >
          <span className={cn("truncate flex-1", (displayValue || value) ? "" : "text-muted")}>
            {triggerDisplayValue}
          </span>
          {isOpen ? <ChevronUp className="h-4 w-4 text-muted shrink-0 ml-2" /> : <ChevronDown className="h-4 w-4 text-muted shrink-0 ml-2" />}
        </button>

        <Portal>
          {isOpen && (
            <div
              ref={contentRef}
              className="absolute z-50 mt-1 w-full max-h-60 overflow-y-auto rounded-lg border border-border bg-surface shadow-lg animate-in fade-in-0 zoom-in-95 duration-100"
              role="listbox"
              aria-label={placeholder}
            >
              {React.Children.map(children, (child) => {
                if (!React.isValidElement(child)) return null;
                const childValue = (child.props as any).value;
                const isSelected = value === childValue;
                return React.cloneElement(child as React.ReactElement<any>, {
                  isSelected,
                  onSelect: () => {
                    onValueChange?.(childValue);
                    setIsOpen(false);
                  },
                });
              })}
            </div>
          )}
        </Portal>
      </div>
    );
  }
);
Select.displayName = "Select";

export interface SelectTriggerProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  children: React.ReactNode;
}

export const SelectTrigger = forwardRef<HTMLButtonElement, SelectTriggerProps>(
  ({ children, className, ...props }, ref) => (
    <button
      ref={ref}
      className={cn(
        "w-full flex items-center justify-between px-3 py-2 text-sm rounded-lg border bg-surface text-foreground",
        "border-border focus:outline-none focus:ring-2 focus:ring-primary/20",
        "hover:border-slate-300 transition-colors",
        className
      )}
      {...props}
    >
      {children}
    </button>
  )
);
SelectTrigger.displayName = "SelectTrigger";

export interface SelectValueProps {
  placeholder?: string;
}

export function SelectValue({ placeholder }: SelectValueProps) {
  return <span className="text-muted">{placeholder}</span>;
}

export interface SelectContentProps extends React.HTMLAttributes<HTMLDivElement> {
  children: React.ReactNode;
}

export const SelectContent = forwardRef<HTMLDivElement, SelectContentProps>(
  ({ children, className, ...props }, ref) => (
    <div
      ref={ref}
      className={cn(
        "relative z-50 mt-1 w-full max-h-60 overflow-y-auto rounded-lg border border-border bg-surface shadow-lg animate-in fade-in-0 zoom-in-95 duration-100",
        className
      )}
      {...props}
    >
      {children}
    </div>
  )
);
SelectContent.displayName = "SelectContent";

export interface SelectItemProps extends React.HTMLAttributes<HTMLDivElement> {
  value: string;
  disabled?: boolean;
  isSelected?: boolean;
  onSelect?: () => void;
}

export const SelectItem = forwardRef<HTMLDivElement, SelectItemProps>(
  ({ value, disabled = false, isSelected = false, onSelect, children, className, ...props }, ref) => (
    <div
      ref={ref}
      role="option"
      aria-selected={isSelected}
      aria-disabled={disabled}
      data-value={value}
      onClick={() => !disabled && onSelect?.()}
      className={cn(
        "relative flex items-center px-3 py-2 text-sm rounded-none hover:bg-slate-100 focus:bg-slate-100 focus:outline-none",
        "cursor-pointer select-none transition-colors",
        disabled && "opacity-50 cursor-not-allowed",
        isSelected && "bg-primary/5 text-primary",
        className
      )}
      {...props}
    >
      {isSelected && <Check className="h-4 w-4 text-primary shrink-0 mr-2" />}
      <span className="truncate flex-1">{children}</span>
    </div>
  )
);
SelectItem.displayName = "SelectItem";