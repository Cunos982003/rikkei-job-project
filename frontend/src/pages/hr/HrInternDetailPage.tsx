import { useParams, useNavigate } from 'react-router-dom';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { ArrowLeft, CheckCircle2, MessageSquare, BarChart3 } from 'lucide-react';
import { InternHeaderBanner } from '@/components/hr/InternHeaderBanner';

// ==========================================
// MOCK DATABASE CHI TIẾT (Khớp với danh sách ở trên)
// ==========================================
const MOCK_DETAIL_DB: Record<string, any> = {
    // --- Dữ liệu của HR1 ---
    'intern-1': {
        hrId: 'hr1',
        internName: "Nguyễn Văn An",
        batchName: "Đợt thực tập Java K20",
        mentorEmail: "mentor1@rikkeijobs.test",
        finalScore: null,
        mentorComment: "Có thái độ tốt, cần cải thiện thêm kỹ năng SQL.",
        tasks: [
            { id: 't1', title: 'Thiết kế Database', score: 9, date: '01/10/2026' },
            { id: 't2', title: 'API Đăng nhập', score: 8, date: '15/10/2026' },
        ],
        chartData: [{ week: 'Tuần 1', count: 1 }, { week: 'Tuần 2', count: 1 }, { week: 'Tuần 3', count: 0 }, { week: 'Tuần 4', count: 0 }]
    },
    'intern-2': {
        hrId: 'hr1',
        internName: "Trần Thị Bình",
        batchName: "Đợt thực tập Frontend K20",
        mentorEmail: "mentor2@rikkeijobs.test",
        finalScore: 8.5, // Đã có điểm
        mentorComment: "Hoàn thành xuất sắc dự án, giao diện rất mượt.",
        tasks: [
            { id: 't1', title: 'Cắt HTML/CSS', score: 9, date: '05/10/2026' },
            { id: 't2', title: 'Làm trang chủ React', score: 8, date: '20/10/2026' },
            { id: 't3', title: 'Fix bug Responsive', score: 8.5, date: '01/11/2026' },
        ],
        chartData: [{ week: 'Tuần 1', count: 1 }, { week: 'Tuần 2', count: 1 }, { week: 'Tuần 3', count: 1 }, { week: 'Tuần 4', count: 0 }]
    },
    'intern-3': {
        hrId: 'hr1',
        internName: "Lê Hoàng Cường",
        batchName: "Đợt thực tập Java K20",
        mentorEmail: "mentor1@rikkeijobs.test",
        finalScore: null,
        mentorComment: "Tư duy logic tốt, chăm chỉ.",
        tasks: [{ id: 't1', title: 'Viết Unit Test', score: 10, date: '10/10/2026' }],
        chartData: [{ week: 'Tuần 1', count: 0 }, { week: 'Tuần 2', count: 1 }, { week: 'Tuần 3', count: 0 }, { week: 'Tuần 4', count: 0 }]
    },

    // --- Dữ liệu của HR2 ---
    'intern-4': {
        hrId: 'hr2',
        internName: "Phạm Minh Dũng",
        batchName: "Đợt thực tập Backend K21",
        mentorEmail: "mentor3@rikkeijobs.test",
        finalScore: null,
        mentorComment: "Đang theo dõi thêm.",
        tasks: [{ id: 't1', title: 'Setup Docker', score: 8, date: '01/11/2026' }],
        chartData: [{ week: 'Tuần 1', count: 1 }, { week: 'Tuần 2', count: 0 }, { week: 'Tuần 3', count: 0 }, { week: 'Tuần 4', count: 0 }]
    },
    'intern-5': {
        hrId: 'hr2',
        internName: "Vũ Thị Hương",
        batchName: "Đợt thực tập Testing K21",
        mentorEmail: "mentor4@rikkeijobs.test",
        finalScore: 9.0,
        mentorComment: "Kỹ năng viết test case rất chi tiết.",
        tasks: [
            { id: 't1', title: 'Test API Auth', score: 9, date: '10/10/2026' },
            { id: 't2', title: 'Automation Test', score: 9, date: '15/11/2026' },
        ],
        chartData: [{ week: 'Tuần 1', count: 0 }, { week: 'Tuần 2', count: 1 }, { week: 'Tuần 3', count: 0 }, { week: 'Tuần 4', count: 1 }]
    },

    // --- Dữ liệu của HR3 ---
    'intern-6': {
        hrId: 'hr3',
        internName: "Đặng Quốc Khánh",
        batchName: "Đợt thực tập Mobile K22",
        mentorEmail: "mentor5@rikkeijobs.test",
        finalScore: null,
        mentorComment: "Nhanh nhẹn, tiếp thu tốt.",
        tasks: [{ id: 't1', title: 'Làm UI Flutter', score: 8.5, date: '20/11/2026' }],
        chartData: [{ week: 'Tuần 1', count: 0 }, { week: 'Tuần 2', count: 0 }, { week: 'Tuần 3', count: 1 }, { week: 'Tuần 4', count: 0 }]
    },
};

export default function HrInternDetailPage() {
    const { userId } = useParams();
    const navigate = useNavigate();

    // ==========================================
    // ĐỔI ID Ở ĐÂY ĐỂ TEST LỖI 404
    // ==========================================
    const CURRENT_HR_ID = 'hr1';

    // Lấy dữ liệu từ Mock DB
    const data = userId ? MOCK_DETAIL_DB[userId] : null;

    // 👇 LOGIC PHÂN QUYỀN (BẮT LỖI 404) 👇
    // Nếu không tìm thấy dữ liệu HOẶC HR hiện tại không phải là người quản lý
    if (!data || data.hrId !== CURRENT_HR_ID) {
        return (
            <div className="container mx-auto py-20 text-center">
                <h1 className="text-6xl font-bold text-red-600 mb-4">404</h1>
                <h2 className="text-2xl font-semibold text-gray-800 mb-2">Không tìm thấy thực tập sinh</h2>
                <p className="text-gray-500 mb-8">Thực tập sinh này không tồn tại hoặc bạn không có quyền truy cập dữ liệu của công ty khác.</p>
                <button onClick={() => navigate('/hr/interns')} className="bg-red-600 text-white px-6 py-2 rounded-lg hover:bg-red-700 transition">
                    Quay lại danh sách
                </button>
            </div>
        );
    }

    // Tính maxCount để biểu đồ không bị tràn
    const maxCount = Math.max(...data.chartData.map((d: any) => d.count), 1);

    return (
        <div className="container mx-auto py-8 px-4 max-w-5xl space-y-6">
            <button onClick={() => navigate(-1)} className="flex items-center gap-2 text-gray-500 hover:text-red-600 transition-colors">
                <ArrowLeft className="w-4 h-4" /> Quay lại danh sách
            </button>

            {/* 1. HEADER BANNER ĐỎ */}
            <InternHeaderBanner
                internName={data.internName}
                batchName={data.batchName}
                mentorEmail={data.mentorEmail}
                finalScore={data.finalScore}
            />

            {/* 2. BIỂU ĐỒ */}
            <Card className="shadow-sm">
                <CardHeader>
                    <CardTitle className="flex items-center gap-2 text-lg">
                        <BarChart3 className="w-5 h-5 text-red-600"/> Tiến độ task theo tuần
                    </CardTitle>
                </CardHeader>
                <CardContent>
                    <div className="flex items-end justify-between gap-4 h-48 pt-4 border-b pb-2">
                        {data.chartData.map((item: any, idx: number) => (
                            <div key={idx} className="flex flex-col items-center flex-1 gap-2 h-full justify-end">
                                <span className="text-sm font-bold text-red-700">{item.count}</span>
                                <div
                                    className="w-full max-w-[60px] bg-red-600 rounded-t-md transition-all duration-500 hover:bg-red-700"
                                    style={{ height: `${(item.count / maxCount) * 100}%` }}
                                ></div>
                            </div>
                        ))}
                    </div>
                    <div className="flex justify-between gap-4 mt-2">
                        {data.chartData.map((item: any, idx: number) => (
                            <span key={idx} className="flex-1 text-center text-xs font-medium text-gray-500">
              {item.week}
            </span>
                        ))}
                    </div>
                </CardContent>
            </Card>

            {/* 3. NHẬN XÉT MENTOR */}
            <Card className="shadow-sm">
                <CardHeader>
                    <CardTitle className="flex items-center gap-2 text-lg">
                        <MessageSquare className="w-5 h-5 text-red-600"/> Nhận xét từ Mentor
                    </CardTitle>
                </CardHeader>
                <CardContent>
                    <p className="text-gray-700 italic bg-gray-50 p-4 rounded-lg border border-gray-100">
                        "{data.mentorComment || 'Chưa có nhận xét'}"
                    </p>
                </CardContent>
            </Card>

            {/* 4. BẢNG TASK */}
            <Card className="shadow-sm">
                <CardHeader>
                    <CardTitle className="flex items-center gap-2 text-lg">
                        <CheckCircle2 className="w-5 h-5 text-red-600"/> Danh sách Task nghiệm thu
                    </CardTitle>
                </CardHeader>
                <CardContent className="p-0 overflow-x-auto">
                    <table className="w-full min-w-[480px] text-sm text-left">
                        <thead className="bg-gray-50 border-b">
                        <tr>
                            <th className="p-4 font-medium">Tên Task</th>
                            <th className="p-4 font-medium text-center">Điểm</th>
                            <th className="p-4 font-medium">Ngày nghiệm thu</th>
                        </tr>
                        </thead>
                        <tbody>
                        {data.tasks.map((task: any) => (
                            <tr key={task.id} className="border-b last:border-0 hover:bg-gray-50 transition-colors">
                                <td className="p-4 font-medium text-gray-900">{task.title}</td>
                                <td className="p-4 text-center text-blue-600 font-bold">{task.score}</td>
                                <td className="p-4 text-gray-600">{task.date}</td>
                            </tr>
                        ))}
                        </tbody>
                    </table>
                </CardContent>
            </Card>
        </div>
    );
}