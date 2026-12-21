import React, {
  createContext,
  useContext,
  useState,
  useRef,
  useEffect,
  useCallback,
  useMemo,
  forwardRef,
} from "react";
import { ChevronDown, ChevronUp, Check } from "lucide-react";
import { cn } from "../../utils/cn";

function extractNodeText(node: React.ReactNode): string {
  if (node === null || node === undefined || typeof node === "boolean") {
    return "";
  }
  if (typeof node === "string" || typeof node === "number") {
    return String(node);
  }
  if (Array.isArray(node)) {
    return node.map(extractNodeText).join("");
  }
  if (React.isValidElement<{ children?: React.ReactNode }>(node)) {
    return extractNodeText(node.props.children);
  }
  return "";
}

function collectSelectLabels(children: React.ReactNode, acc: Record<string, string>) {
  React.Children.forEach(children, (child) => {
    if (!React.isValidElement<{ value?: unknown; children?: React.ReactNode }>(child)) {
      return;
    }
    if (typeof child.props.value === "string") {
      const text = extractNodeText(child.props.children).trim();
      if (text) {
        acc[child.props.value] = text;
      }
    }
    if (child.props.children) {
      collectSelectLabels(child.props.children, acc);
    }
  });
}

interface SelectContextValue {
  value?: string;
  onValueChange?: (value: string) => void;
  isOpen: boolean;
  setIsOpen: React.Dispatch<React.SetStateAction<boolean>>;
  disabled: boolean;
  placeholder?: string;
  displayValue?: string;
  selectedLabel?: string;
  registerLabel: (val: string, label: string) => void;
}

const SelectContext = createContext<SelectContextValue | null>(null);

export interface SelectProps extends React.HTMLAttributes<HTMLDivElement> {
  value?: string;
  onValueChange?: (value: string) => void;
  children: React.ReactNode;
  disabled?: boolean;
  placeholder?: string;
  displayValue?: string;
}

export const Select = forwardRef<HTMLDivElement, SelectProps>(
  (
    {
      value,
      onValueChange,
      children,
      disabled = false,
      placeholder,
      displayValue,
      className,
      ...props
    },
    ref
  ) => {
    const [isOpen, setIsOpen] = useState(false);
    const [labels, setLabels] = useState<Record<string, string>>({});
    const containerRef = useRef<HTMLDivElement>(null);

    const registerLabel = useCallback((val: string, label: string) => {
      setLabels((prev) => (prev[val] === label ? prev : { ...prev, [val]: label }));
    }, []);

    const eagerLabels = useMemo(() => {
      const acc: Record<string, string> = {};
      collectSelectLabels(children, acc);
      return acc;
    }, [children]);

    useEffect(() => {
      if (!isOpen) return;
      const handleClickOutside = (event: MouseEvent) => {
        const target = event.target as Node;
        if (containerRef.current && !containerRef.current.contains(target)) {
          setIsOpen(false);
        }
      };
      const handleEscape = (event: KeyboardEvent) => {
        if (event.key === "Escape") {
          setIsOpen(false);
        }
      };
      document.addEventListener("mousedown", handleClickOutside);
      document.addEventListener("keydown", handleEscape);
      return () => {
        document.removeEventListener("mousedown", handleClickOutside);
        document.removeEventListener("keydown", handleEscape);
      };
    }, [isOpen]);

    const setRefs = useCallback(
      (node: HTMLDivElement | null) => {
        containerRef.current = node;
        if (typeof ref === "function") {
          ref(node);
        } else if (ref) {
          ref.current = node;
        }
      },
      [ref]
    );

    const selectedLabel =
      value !== undefined ? (eagerLabels[value] ?? labels[value]) : undefined;

    return (
      <SelectContext.Provider
        value={{
          value,
          onValueChange,
          isOpen,
          setIsOpen,
          disabled,
          placeholder,
          displayValue,
          selectedLabel,
          registerLabel,
        }}
      >
        <div ref={setRefs} className={cn("relative inline-block w-full", className)} {...props}>
          {children}
        </div>
      </SelectContext.Provider>
    );
  }
);
Select.displayName = "Select";

export interface SelectTriggerProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  children: React.ReactNode;
}

export const SelectTrigger = forwardRef<HTMLButtonElement, SelectTriggerProps>(
  ({ children, className, disabled, onClick, ...props }, ref) => {
    const ctx = useContext(SelectContext);
    const isDisabled = Boolean(disabled || ctx?.disabled);
    const isOpen = Boolean(ctx?.isOpen);

    return (
      <button
        ref={ref}
        type="button"
        disabled={isDisabled}
        onClick={(e) => {
          if (!isDisabled) {
            ctx?.setIsOpen((prev) => !prev);
          }
          onClick?.(e);
        }}
        aria-haspopup="listbox"
        aria-expanded={isOpen}
        className={cn(
          "w-full flex items-center justify-between px-3 py-2 text-sm rounded-lg border bg-surface text-foreground text-left",
          "border-border focus:outline-none focus:ring-2 focus:ring-primary/20",
          "disabled:opacity-50 disabled:cursor-not-allowed",
          "hover:border-slate-300 transition-colors cursor-pointer",
          className
        )}
        {...props}
      >
        <span className="truncate flex-1">{children}</span>
        {isOpen ? (
          <ChevronUp className="h-4 w-4 text-muted shrink-0 ml-2" />
        ) : (
          <ChevronDown className="h-4 w-4 text-muted shrink-0 ml-2" />
        )}
      </button>
    );
  }
);
SelectTrigger.displayName = "SelectTrigger";

export interface SelectValueProps {
  placeholder?: string;
}

export function SelectValue({ placeholder }: SelectValueProps) {
  const ctx = useContext(SelectContext);
  const text =
    ctx?.displayValue ||
    ctx?.selectedLabel ||
    (ctx?.value ? ctx.value : undefined) ||
    placeholder ||
    ctx?.placeholder ||
    "Chọn...";
  const hasValue = Boolean(ctx?.displayValue || ctx?.selectedLabel || ctx?.value);

  return <span className={cn(!hasValue && "text-muted")}>{text}</span>;
}

export interface SelectContentProps extends React.HTMLAttributes<HTMLDivElement> {
  children: React.ReactNode;
}

export const SelectContent = forwardRef<HTMLDivElement, SelectContentProps>(
  ({ children, className, ...props }, ref) => {
    const ctx = useContext(SelectContext);
    if (!ctx?.isOpen) return null;

    return (
      <div
        ref={ref}
        role="listbox"
        aria-label={ctx.placeholder}
        className={cn(
          "absolute left-0 top-full z-[70] mt-1.5 w-full min-w-[160px] max-h-64 overflow-y-auto rounded-lg border border-slate-200 bg-white py-1 shadow-lg",
          className
        )}
        {...props}
      >
        {children}
      </div>
    );
  }
);
SelectContent.displayName = "SelectContent";

export interface SelectItemProps extends React.HTMLAttributes<HTMLDivElement> {
  value: string;
  disabled?: boolean;
}

export const SelectItem = forwardRef<HTMLDivElement, SelectItemProps>(
  ({ value, disabled = false, children, className, onClick, ...props }, ref) => {
    const ctx = useContext(SelectContext);
    const isSelected = ctx?.value === value;
    const itemRef = useRef<HTMLDivElement>(null);

    useEffect(() => {
      if (typeof children === "string" || typeof children === "number") {
        ctx?.registerLabel(value, String(children));
      } else if (itemRef.current?.textContent) {
        ctx?.registerLabel(value, itemRef.current.textContent.trim());
      }
    }, [value, children, ctx]);

    const setRefs = (node: HTMLDivElement | null) => {
      itemRef.current = node;
      if (typeof ref === "function") {
        ref(node);
      } else if (ref) {
        ref.current = node;
      }
    };

    return (
      <div
        ref={setRefs}
        role="option"
        aria-selected={isSelected}
        aria-disabled={disabled}
        data-value={value}
        onClick={(e) => {
          if (disabled) return;
          ctx?.onValueChange?.(value);
          ctx?.setIsOpen(false);
          onClick?.(e);
        }}
        className={cn(
          "relative flex items-center px-3 py-2 text-sm hover:bg-slate-100 focus:bg-slate-100 focus:outline-none",
          "cursor-pointer select-none transition-colors",
          disabled && "opacity-50 cursor-not-allowed",
          isSelected && "bg-primary/5 text-primary font-medium",
          className
        )}
        {...props}
      >
        {isSelected && <Check className="h-4 w-4 text-primary shrink-0 mr-2" />}
        <span className="truncate flex-1">{children}</span>
      </div>
    );
  }
);
SelectItem.displayName = "SelectItem";
