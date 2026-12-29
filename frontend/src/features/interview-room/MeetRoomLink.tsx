import type { MouseEvent, ReactNode } from "react";
import { useNavigate } from "react-router-dom";
import {
  isInternalMeetHref,
  openMeetRoomWindow,
  resolveMeetRoomHref,
} from "./meetLinkUtils";

interface MeetRoomLinkProps {
  meetUrl?: string | null;
  scheduleId?: string | null;
  className?: string;
  title?: string;
  children: ReactNode;
}

export function MeetRoomLink({
  meetUrl,
  scheduleId,
  className,
  title,
  children,
}: MeetRoomLinkProps) {
  const navigate = useNavigate();
  const href = resolveMeetRoomHref(meetUrl, scheduleId);

  if (isInternalMeetHref(href)) {
    const handleClick = (e: MouseEvent<HTMLAnchorElement>) => {
      // Giữ hành vi mặc định nếu người dùng chủ động Ctrl/Cmd/Shift/middle-click
      if (e.metaKey || e.ctrlKey || e.shiftKey || e.altKey || e.button !== 0) {
        return;
      }
      e.preventDefault();
      const opened = openMeetRoomWindow(href, scheduleId);
      if (!opened) {
        navigate(href);
      }
    };

    return (
      <a
        href={href}
        onClick={handleClick}
        className={className}
        title={title}
      >
        {children}
      </a>
    );
  }

  if (href === "#") {
    return (
      <span className={className} title={title}>
        {children}
      </span>
    );
  }

  return (
    <a
      href={href}
      target="_blank"
      rel="noopener noreferrer"
      className={className}
      title={title}
    >
      {children}
    </a>
  );
}
