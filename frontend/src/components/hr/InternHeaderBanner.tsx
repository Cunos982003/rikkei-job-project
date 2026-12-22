import { Briefcase, Building2, Calendar, CheckCircle2, Clock } from "lucide-react";
import { Badge } from "@/components/ui/badge";

interface InternHeaderBannerProps {
    internName: string;
    batchName: string;
    mentorEmail: string;
    mentorName?: string | null;
    jobTitle?: string | null;
    companyName?: string | null;
    finalScore: number | null; // null nghĩa là đang thực tập (trừ khi đã hoàn thành/đóng)
    status?: string | null;
}

export function InternHeaderBanner({
                                       internName,
                                       batchName,
                                       mentorEmail,
                                       mentorName,
                                       jobTitle,
                                       companyName,
                                       finalScore,
                                       status,
                                   }: InternHeaderBannerProps) {
    const normalizedStatus = status ? status.trim().toUpperCase() : "";
    const isCompleted = normalizedStatus === "COMPLETED" || normalizedStatus === "ĐÃ HOÀN THÀNH";
    const isClosed = normalizedStatus === "CLOSED" || normalizedStatus === "ĐÃ ĐÓNG";
    const mentorDisplay = mentorName && mentorEmail && mentorName !== mentorEmail
        ? `${mentorName} (${mentorEmail})`
        : mentorName || mentorEmail;

    return (
        <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4 bg-gradient-to-r from-primary-light via-surface to-surface border border-primary-border text-foreground p-6 rounded-xl shadow-xs">
            {/* Cột trái: Tên, JD và Đợt thực tập */}
            <div className="space-y-1">
                <h1 className="text-2xl font-bold text-foreground">{internName}</h1>
                <p className="text-muted flex items-center gap-2">
                    <Calendar className="w-4 h-4 text-primary shrink-0" /> {batchName}
                </p>
                {(jobTitle || companyName) && (
                    <div className="flex flex-wrap items-center gap-3 text-xs text-muted pt-0.5">
                        {jobTitle && (
                            <span className="inline-flex items-center gap-1.5 font-medium text-foreground">
                                <Briefcase className="w-3.5 h-3.5 text-primary shrink-0" />
                                {jobTitle}
                            </span>
                        )}
                        {companyName && (
                            <span className="inline-flex items-center gap-1.5">
                                <Building2 className="w-3.5 h-3.5 shrink-0" />
                                {companyName}
                            </span>
                        )}
                    </div>
                )}
            </div>

            {/* Cột phải: Mentor và Trạng thái/Điểm */}
            <div className="text-left sm:text-right">
                <p className="text-sm text-muted">Mentor: {mentorDisplay}</p>
                {finalScore != null ? (
                    <div className="mt-1 flex flex-col sm:items-end gap-1">
                        <p className="text-2xl font-bold text-primary">
                            Điểm: {Number(finalScore)}/{Number(finalScore) > 10 ? 100 : 10}
                        </p>
                        {isCompleted && (
                            <Badge className="w-fit bg-emerald-50 text-emerald-700 border border-emerald-200 hover:bg-emerald-100 gap-1">
                                <CheckCircle2 className="w-3 h-3" /> Đã hoàn thành
                            </Badge>
                        )}
                    </div>
                ) : isCompleted ? (
                    <Badge className="mt-2 bg-emerald-50 text-emerald-700 border border-emerald-200 hover:bg-emerald-100 gap-1">
                        <CheckCircle2 className="w-3 h-3" /> Đã hoàn thành
                    </Badge>
                ) : isClosed ? (
                    <Badge className="mt-2 bg-slate-100 text-slate-700 border border-slate-200 hover:bg-slate-200">
                        Đã đóng
                    </Badge>
                ) : (
                    <Badge className="mt-2 bg-amber-50 text-amber-700 border border-amber-200 hover:bg-amber-100 gap-1">
                        <Clock className="w-3 h-3" /> Đang thực tập
                    </Badge>
                )}
            </div>
        </div>
    );
}