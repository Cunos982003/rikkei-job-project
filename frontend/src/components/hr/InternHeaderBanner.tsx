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
        <div className="flex flex-col sm:flex-row justify-between items-start sm:items-center gap-4 bg-gradient-to-r from-primary/15 via-card to-card border border-primary/20 text-foreground p-6 rounded-xl shadow-sm">
            {/* Cột trái: Tên và Đợt thực tập */}
            <div>
                <h1 className="text-2xl font-bold text-foreground">{internName}</h1>
                <p className="text-muted-foreground flex items-center gap-2 mt-1">
                    <Calendar className="w-4 h-4 text-primary" /> {batchName}
                </p>
            </div>

            {/* Cột phải: Mentor và Trạng thái/Điểm */}
            <div className="text-left sm:text-right">
                <p className="text-sm text-muted-foreground">Mentor: {mentorEmail}</p>
                {finalScore != null ? (
                    <p className="text-2xl font-bold text-primary mt-1">
                        Điểm: {Number(finalScore)}/{Number(finalScore) > 10 ? 100 : 10}
                    </p>
                ) : (
                    <Badge className="mt-2 bg-amber-500/15 text-amber-500 border border-amber-500/30 hover:bg-amber-500/20 gap-1">
                        <Clock className="w-3 h-3" /> Đang thực tập
                    </Badge>
                )}
            </div>
        </div>
    );
}