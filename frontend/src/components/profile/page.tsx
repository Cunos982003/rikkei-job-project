import { useState } from "react";
import { InternshipIocCard } from "./InternshipIocCard"; // Import từ cùng thư mục
import { User, GraduationCap, Award, Star, Briefcase, Lock } from "lucide-react";

export default function CandidateProfilePage() {
    // STATE QUẢN LÝ TAB ĐANG CHỌN
    const [activeTab, setActiveTab] = useState("info");

    // ==========================================
    // DỮ LIỆU MẪU (MOCK DATA) ĐỂ TEST GIAO DIỆN
    // Khi nào Backend API chạy được, bạn thay thế bằng useEffect gọi API
    // ==========================================
    const mockInternshipData = {
        batchName: "Đợt thực tập IOC - Kỳ Spring 2026",
        topic: "Xây dựng hệ thống Microservices Rikkei Jobs",
        mentorName: "Nguyễn Văn Mentor (Java Backend)",
        finalScore: null, // Thử đổi thành 85 để xem giao diện có điểm
        tasks: [
            { id: "1", name: "Thiết kế Database (PostgreSQL)", score: 90, acceptedAt: "15/01/2026" },
            { id: "2", name: "Xây dựng API Authentication (JWT)", score: 85, acceptedAt: "22/01/2026" },
            { id: "3", name: "Làm giao diện Profile (React)", score: 80, acceptedAt: "29/01/2026" },
            { id: "4", name: "Viết Unit Test cho API", score: 95, acceptedAt: "05/02/2026" },
        ]
    };

    // Danh sách các Tab
    const tabs = [
        { id: "info", label: "Thông tin", icon: <User className="w-4 h-4" /> },
        { id: "education", label: "Học vấn", icon: <GraduationCap className="w-4 h-4" /> },
        { id: "certificates", label: "Chứng chỉ", icon: <Award className="w-4 h-4" /> },
        { id: "skills", label: "Kỹ năng", icon: <Star className="w-4 h-4" /> },
        { id: "portfolio", label: "Portfolio", icon: <Briefcase className="w-4 h-4" /> },
    ];

    return (
        <div className="container mx-auto max-w-6xl py-8 px-4">

            {/* TAB NAVIGATION */}
            <div className="flex border-b border-slate-200 mb-8 overflow-x-auto">
                {tabs.map((tab) => (
                    <button
                        key={tab.id}
                        onClick={() => setActiveTab(tab.id)}
                        className={`flex items-center gap-2 px-6 py-3 font-medium text-sm transition-colors border-b-2 whitespace-nowrap ${
                            activeTab === tab.id
                                ? "border-red-600 text-red-600 bg-red-50/50"
                                : "border-transparent text-slate-600 hover:text-red-600 hover:bg-slate-50"
                        }`}
                    >
                        {tab.icon}
                        {tab.label}
                    </button>
                ))}
            </div>

            {/* NỘI DUNG TAB THÔNG TIN */}
            {activeTab === "info" && (
                <div className="space-y-6">

                    {/* 🌟 THẺ THỰC TẬP IOC ĐƯỢC CHÈN VÀO ĐÂY 🌟 */}
                    <InternshipIocCard
                        batchName={mockInternshipData.batchName}
                        topic={mockInternshipData.topic}
                        mentorName={mockInternshipData.mentorName}
                        finalScore={mockInternshipData.finalScore}
                        tasks={mockInternshipData.tasks}
                    />
                    {/* 🌟 KẾT THÚC THẺ THỰC TẬP IOC 🌟 */}

                    {/* Khối thông tin LMS hiện tại của bạn (giữ nguyên giao diện cũ) */}
                    <div className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm">
                        <div className="flex items-center justify-between mb-4">
                            <h2 className="text-lg font-bold text-slate-800 flex items-center gap-2">
                                <User className="w-5 h-5 text-slate-500" />
                                Thông tin từ LMS (Tự động đồng bộ)
                            </h2>
                            <span className="bg-slate-100 text-slate-600 px-3 py-1 rounded-full text-xs font-medium flex items-center gap-1">
                <Lock className="w-3 h-3" /> Đã khóa
              </span>
                        </div>
                        <p className="text-sm text-slate-500 mb-6">
                            Các trường này được tự động điền từ Rikkei LMS khi bạn đăng nhập lần đầu và không thể chỉnh sửa thủ công.
                        </p>

                        <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                            <div>
                                <label className="block text-sm font-medium text-slate-700 mb-1.5">Họ và tên</label>
                                <div className="flex items-center gap-2 px-3 py-2 bg-slate-50 border border-slate-200 rounded-md text-slate-500">
                                    <User className="w-4 h-4" /> Nguyễn Văn An
                                </div>
                                <p className="text-xs text-slate-400 mt-1.5">Đồng bộ từ LMS</p>
                            </div>

                            <div>
                                <label className="block text-sm font-medium text-slate-700 mb-1.5">Email</label>
                                <div className="flex items-center gap-2 px-3 py-2 bg-slate-50 border border-slate-200 rounded-md text-slate-500">
                                    <span className="text-slate-400">@</span> candidate1@rikkeijobs.test
                                </div>
                                <p className="text-xs text-slate-400 mt-1.5">Đồng bộ từ LMS</p>
                            </div>
                        </div>
                    </div>

                </div>
            )}

            {/* CÁC TAB KHÁC (Render rỗng tạm thời) */}
            {activeTab !== "info" && (
                <div className="p-8 text-center text-slate-500 bg-white border border-slate-200 rounded-xl">
                    Nội dung tab {tabs.find(t => t.id === activeTab)?.label} đang được cập nhật...
                </div>
            )}
        </div>
    );
}