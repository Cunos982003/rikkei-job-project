import { Calendar, Clock } from "lucide-react";
import { Badge } from "@/components/ui/badge";

interface InternHeaderBannerProps {
    internName: string;
    batchName: string;
    mentorEmail: string;
    finalScore: number | null; // null nghĩa là đang thực tập, có số là đã có điểm
}

export function InternHeaderBanner({
                                       internName,
                                       batchName,
                                       mentorEmail,
                                       finalScore,
                                   }: InternHeaderBannerProps) {
    return (
        <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4 bg-gradient-to-r from-primary-light via-surface to-surface border border-primary-border text-foreground p-6 rounded-xl shadow-xs">
            {/* Cột trái: Tên và Đợt thực tập */}
            <div>
                <h1 className="text-2xl font-bold text-foreground">{internName}</h1>
                <p className="text-muted flex items-center gap-2 mt-1">
                    <Calendar className="w-4 h-4 text-primary" /> {batchName}
                </p>
            </div>

            {/* Cột phải: Mentor và Trạng thái/Điểm */}
            <div className="text-left sm:text-right">
                <p className="text-sm text-muted">Mentor: {mentorEmail}</p>
                {finalScore != null ? (
                    <p className="text-2xl font-bold text-primary mt-1">
                        Điểm: {Number(finalScore)}/{Number(finalScore) > 10 ? 100 : 10}
                    </p>
                ) : (
                    <Badge className="mt-2 bg-amber-50 text-amber-700 border border-amber-200 hover:bg-amber-100 gap-1">
                        <Clock className="w-3 h-3" /> Đang thực tập
                    </Badge>
                )}
            </div>
        </div>
    );
}