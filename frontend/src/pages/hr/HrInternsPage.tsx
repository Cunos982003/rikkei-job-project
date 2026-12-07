import { useNavigate } from 'react-router-dom';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Users, ChevronRight, Clock, CheckCircle2 } from 'lucide-react';
import { Badge } from '@/components/ui/badge';

// ==========================================
// MOCK DATABASE: 6 THỰC TẬP SINH (KHÔNG TRÙNG TÊN)
// Chia làm 3 HR quản lý (hr1, hr2, hr3)
// ==========================================
const MOCK_INTERNS_DB = [
    // --- Công ty A (Do HR1 quản lý) ---
    { userId: 'intern-1', internName: 'Nguyễn Văn An', batchName: 'Đợt thực tập Java K20', status: 'Đang thực tập', hrId: 'hr1' },
    { userId: 'intern-2', internName: 'Trần Thị Bình', batchName: 'Đợt thực tập Frontend K20', status: 'Đã kết thúc', hrId: 'hr1' },
    { userId: 'intern-3', internName: 'Lê Hoàng Cường', batchName: 'Đợt thực tập Java K20', status: 'Đang thực tập', hrId: 'hr1' },

    // --- Công ty B (Do HR2 quản lý) ---
    { userId: 'intern-4', internName: 'Phạm Minh Dũng', batchName: 'Đợt thực tập Backend K21', status: 'Đang thực tập', hrId: 'hr2' },
    { userId: 'intern-5', internName: 'Vũ Thị Hương', batchName: 'Đợt thực tập Testing K21', status: 'Đã kết thúc', hrId: 'hr2' },

    // --- Công ty C (Do HR3 quản lý) ---
    { userId: 'intern-6', internName: 'Đặng Quốc Khánh', batchName: 'Đợt thực tập Mobile K22', status: 'Đang thực tập', hrId: 'hr3' },
];

export default function HrInternsPage() {
    const navigate = useNavigate();

    // ==========================================
    // ĐỔI ID Ở ĐÂY ĐỂ TEST CÁC TÀI KHOẢN HR KHÁC NHAU
    // Thử đổi thành: 'hr1', 'hr2', hoặc 'hr3'
    // ==========================================
    const CURRENT_HR_ID = 'hr1';

    // Lọc danh sách: Chỉ lấy thực tập sinh thuộc quyền HR hiện tại
    const myInterns = MOCK_INTERNS_DB.filter(intern => intern.hrId === CURRENT_HR_ID);

    return (
        <div className="container mx-auto py-8 px-4 max-w-5xl space-y-6">
            <div className="flex items-center justify-between mb-6">
                <div className="flex items-center gap-2">
                    <Users className="w-6 h-6 text-red-600" />
                    <h1 className="text-2xl font-bold text-gray-800">Thực tập sinh của tôi</h1>
                </div>
                <Badge variant="outline" className="text-sm border-red-200 bg-red-50 text-red-700">
                    Đang đăng nhập: {CURRENT_HR_ID}
                </Badge>
            </div>

            {myInterns.length === 0 ? (
                <div className="text-center p-10 bg-white rounded-xl border border-dashed border-gray-300">
                    <Users className="w-12 h-12 text-gray-400 mx-auto mb-3" />
                    <h3 className="text-lg font-medium text-gray-900">Chưa có thực tập sinh nào</h3>
                    <p className="text-gray-500 mt-1">Bạn chưa được phân công quản lý thực tập sinh nào trong đợt này.</p>
                </div>
            ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    {myInterns.map((intern) => (
                        <Card
                            key={intern.userId}
                            className="cursor-pointer hover:border-red-400 hover:shadow-md transition-all border-slate-200"
                            onClick={() => navigate(`/hr/interns/${intern.userId}`)}
                        >
                            <CardHeader className="pb-2 flex flex-row items-center justify-between">
                                <CardTitle className="text-lg font-bold text-slate-800">{intern.internName}</CardTitle>
                                <ChevronRight className="w-5 h-5 text-gray-400" />
                            </CardHeader>
                            <CardContent>
                                <p className="text-sm text-gray-600 mb-3">{intern.batchName}</p>
                                <Badge
                                    variant="outline"
                                    className={intern.status === 'Đang thực tập'
                                        ? 'bg-yellow-50 text-yellow-700 border-yellow-200 gap-1'
                                        : 'bg-green-50 text-green-700 border-green-200 gap-1'}
                                >
                                    {intern.status === 'Đang thực tập' ? <Clock className="w-3 h-3" /> : <CheckCircle2 className="w-3 h-3" />}
                                    {intern.status}
                                </Badge>
                            </CardContent>
                        </Card>
                    ))}
                </div>
            )}
        </div>
    );
}