import { Briefcase, CheckCircle2, User, BookOpen, Star, Calendar } from "lucide-react";

// Định nghĩa kiểu dữ liệu
interface Task {
    id: string;
    name: string;
    score: number;
    acceptedAt: string;
}

interface InternshipIocProps {
    batchName: string;
    topic: string;
    mentorName: string;
    finalScore: number | null;
    tasks: Task[];
}

export const InternshipIocCard = ({
                                      batchName,
                                      topic,
                                      mentorName,
                                      finalScore,
                                      tasks,
                                  }: InternshipIocProps) => {
    return (
        <div className="w-full bg-white rounded-xl shadow-sm border border-blue-100 overflow-hidden mb-6">
            {/* Header Thẻ */}
            <div className="bg-blue-50/50 px-6 py-4 border-b border-blue-100 flex flex-row items-center justify-between">
                <h3 className="text-lg font-bold flex items-center gap-2 text-blue-800">
                    <Briefcase className="w-5 h-5" />
                    Thực tập IOC
                </h3>
                <span className="bg-green-100 text-green-700 border border-green-200 px-3 py-1 rounded-full text-xs font-semibold flex items-center gap-1">
          <CheckCircle2 className="w-3.5 h-3.5" />
          Đã xác thực từ lms-pm
        </span>
            </div>

            {/* Nội dung Thẻ */}
            <div className="p-6 space-y-6">
                {/* Thông tin cơ bản */}
                <div className="grid grid-cols-1 md:grid-cols-2 gap-y-4 gap-x-8 text-sm">
                    <div>
                        <p className="text-slate-500 mb-1">Đợt thực tập</p>
                        <p className="font-semibold text-slate-800">{batchName}</p>
                    </div>
                    <div>
                        <p className="text-slate-500 mb-1">Đề tài</p>
                        <p className="font-semibold text-slate-800">{topic}</p>
                    </div>
                    <div>
                        <p className="text-slate-500 mb-1">Mentor hướng dẫn</p>
                        <p className="font-semibold text-slate-800 flex items-center gap-1.5">
                            <User className="w-4 h-4 text-slate-400" /> {mentorName}
                        </p>
                    </div>
                    <div>
                        <p className="text-slate-500 mb-1">Điểm cuối kỳ</p>
                        {finalScore !== null ? (
                            <p className="font-bold text-lg text-orange-600 flex items-center gap-1.5">
                                <Star className="w-5 h-5 fill-orange-500 text-orange-500" /> {finalScore} / 100
                            </p>
                        ) : (
                            <span className="inline-block bg-yellow-100 text-yellow-800 border border-yellow-200 px-3 py-1 rounded-full text-xs font-semibold mt-1">
                Đang thực tập
              </span>
                        )}
                    </div>
                </div>

                {/* Danh sách Task */}
                <div className="pt-4 border-t border-slate-100">
                    <p className="text-sm font-bold text-slate-800 mb-3 flex items-center gap-2">
                        <BookOpen className="w-4 h-4 text-blue-600" />
                        Danh sách task đã nghiệm thu ({tasks.length})
                    </p>
                    <div className="space-y-2 max-h-60 overflow-y-auto pr-2 custom-scrollbar">
                        {tasks.length > 0 ? tasks.map((task) => (
                            <div key={task.id} className="flex flex-col sm:flex-row sm:justify-between sm:items-center text-sm p-3 bg-slate-50 rounded-lg border border-slate-100 hover:bg-slate-100 transition-colors">
                                <span className="font-medium text-slate-700 mb-1 sm:mb-0">{task.name}</span>
                                <div className="flex items-center gap-4 shrink-0">
                                    <span className="font-bold text-blue-600 bg-blue-50 px-2 py-0.5 rounded text-xs">{task.score} điểm</span>
                                    <span className="text-slate-400 text-xs flex items-center gap-1">
                    <Calendar className="w-3 h-3" /> {task.acceptedAt}
                  </span>
                                </div>
                            </div>
                        )) : (
                            <p className="text-sm text-slate-500 italic p-2">Chưa có task nào được nghiệm thu.</p>
                        )}
                    </div>
                </div>
            </div>
        </div>
    );
};