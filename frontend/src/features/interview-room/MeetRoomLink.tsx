import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { isInternalMeetHref, resolveMeetRoomHref } from "./meetLinkUtils";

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
  const href = resolveMeetRoomHref(meetUrl, scheduleId);
  if (isInternalMeetHref(href)) {
    return (
      <Link to={href} className={className} title={title}>
        {children}
      </Link>
    );
  }
  return (
    <a
      href={href}
      target="_blank"
      rel="noreferrer"
      className={className}
      title={title}
    >
      {children}
    </a>
  );
}
