import { useState, useRef, useEffect, useCallback } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { cn } from "../../utils/cn";

interface NavigationSliderProps {
  children: React.ReactNode;
  className?: string;
  showArrows?: boolean;
  scrollStep?: number;
}

export const NavigationSlider: React.FC<NavigationSliderProps> = ({
  children,
  className,
  showArrows = true,
  scrollStep = 320,
}) => {
  const containerRef = useRef<HTMLDivElement>(null);
  const [showLeftArrow, setShowLeftArrow] = useState(false);
  const [showRightArrow, setShowRightArrow] = useState(false);
  const [isDragging, setIsDragging] = useState(false);
  const [startX, setStartX] = useState(0);
  const [scrollLeft, setScrollLeft] = useState(0);

  const checkScroll = useCallback(() => {
    const container = containerRef.current;
    if (!container) return;

    const { scrollLeft, scrollWidth, clientWidth } = container;
    setShowLeftArrow(scrollLeft > 10);
    setShowRightArrow(scrollLeft + clientWidth < scrollWidth - 10);
  }, []);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;

    checkScroll();
    const observer = new ResizeObserver(checkScroll);
    observer.observe(container);
    return () => observer.disconnect();
  }, [checkScroll]);

  const scrollLeftFn = useCallback(() => {
    const container = containerRef.current;
    if (container) {
      container.scrollBy({ left: -scrollStep, behavior: "smooth" });
    }
  }, [scrollStep]);

  const scrollRightFn = useCallback(() => {
    const container = containerRef.current;
    if (container) {
      container.scrollBy({ left: scrollStep, behavior: "smooth" });
    }
  }, [scrollStep]);

  const handleMouseDown = (e: React.MouseEvent) => {
    const container = containerRef.current;
    if (!container) return;
    setIsDragging(true);
    setStartX(e.pageX - container.offsetLeft);
    setScrollLeft(container.scrollLeft);
  };

  const handleMouseMove = (e: React.MouseEvent) => {
    if (!isDragging || !containerRef.current) return;
    e.preventDefault();
    const x = e.pageX - containerRef.current.offsetLeft;
    const walk = (x - startX) * 1.5;
    containerRef.current.scrollLeft = scrollLeft - walk;
  };

  const handleMouseUp = () => {
    setIsDragging(false);
  };

  const handleMouseLeave = () => {
    setIsDragging(false);
  };

  // Touch events for mobile
  const handleTouchStart = (e: React.TouchEvent) => {
    const container = containerRef.current;
    if (!container) return;
    setIsDragging(true);
    setStartX(e.touches[0].pageX - container.offsetLeft);
    setScrollLeft(container.scrollLeft);
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    if (!isDragging || !containerRef.current) return;
    const x = e.touches[0].pageX - containerRef.current.offsetLeft;
    const walk = (x - startX) * 1.5;
    containerRef.current.scrollLeft = scrollLeft - walk;
  };

  const handleTouchEnd = () => {
    setIsDragging(false);
  };

  const handleWheel = (e: React.WheelEvent) => {
    if (e.deltaY !== 0) {
      e.preventDefault();
      containerRef.current?.scrollBy({ left: e.deltaY * 2, behavior: "auto" });
    }
  };

  return (
    <div className={cn("relative", className)}>
      {/* Left Arrow */}
      {showArrows && showLeftArrow && (
        <button
          type="button"
          onClick={scrollLeftFn}
          className="absolute left-0 top-1/2 -translate-y-1/2 z-10 p-1.5 rounded-full bg-white/90 backdrop-blur-sm border border-slate-200 text-slate-600 hover:bg-slate-50 hover:text-primary shadow-lg transition-all duration-200 focus:outline-none focus:ring-2 focus:ring-primary focus:ring-offset-2 lg:hidden"
          aria-label="Cuộn trái"
        >
          <ChevronLeft className="h-5 w-5" />
        </button>
      )}

      {/* Scrollable Container */}
      <div
        ref={containerRef}
        className="flex gap-1 xl:gap-2 whitespace-nowrap overflow-x-auto scrollbar-hide pb-1
          touch-pan-x
          -ml-1 pl-1
          lg:overflow-visible lg:pb-0 lg:pl-0
          [&::-webkit-scrollbar]:hidden
          scrollbar-hide"
        onScroll={checkScroll}
        onWheel={handleWheel}
        onMouseDown={handleMouseDown}
        onMouseMove={handleMouseMove}
        onMouseUp={handleMouseUp}
        onMouseLeave={handleMouseLeave}
        onTouchStart={handleTouchStart}
        onTouchMove={handleTouchMove}
        onTouchEnd={handleTouchEnd}
        style={{ scrollSnapType: "x mandatory" }}
      >
        {children}
      </div>

      {/* Right Arrow */}
      {showArrows && showRightArrow && (
        <button
          type="button"
          onClick={scrollRightFn}
          className="absolute right-0 top-1/2 -translate-y-1/2 z-10 p-1.5 rounded-full bg-white/90 backdrop-blur-sm border border-slate-200 text-slate-600 hover:bg-slate-50 hover:text-primary shadow-lg transition-all duration-200 focus:outline-none focus:ring-2 focus:ring-primary focus:ring-offset-2 lg:hidden"
          aria-label="Cuộn phải"
        >
          <ChevronRight className="h-5 w-5" />
        </button>
      )}

      {/* Gradient fade indicators for desktop */}
      <div className="hidden lg:absolute lg:inset-y-0 lg:left-0 lg:w-8 lg:pointer-events-none bg-gradient-to-r from-surface via-surface/50 to-transparent" />
      <div className="hidden lg:absolute lg:inset-y-0 lg:right-0 lg:w-8 lg:pointer-events-none bg-gradient-to-l from-surface via-surface/50 to-transparent" />
    </div>
  );
};