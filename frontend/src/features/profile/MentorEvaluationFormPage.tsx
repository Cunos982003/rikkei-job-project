import { useState, useEffect } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { useMutation, useQueryClient, useQuery } from '@tanstack/react-query';
import { Button } from '../../components/common/Button';
import { api } from '@/api/client';
import { UserCircle, ChevronDown, Loader2, Save, CheckCircle2 } from 'lucide-react';

interface Student {
    userId: string;
    fullName: string;
    batchName: string;
}

export default function MentorEvaluationFormPage() {
    const { id: evaluationId } = useParams();
    const navigate = useNavigate();
    const queryClient = useQueryClient();

    const { data: students = [], isLoading: isLoadingStudents } = useQuery({
        queryKey: ['mentor-students'],
        queryFn: async () => {
            const res = await api.get<any>('/api/v1/mentor/students');
            return res.data.data as Student[];
        }
    });

    const [selectedStudentId, setSelectedStudentId] = useState<string>("");

    useEffect(() => {
        if (students.length > 0 && !selectedStudentId) {
            setSelectedStudentId(students[0].userId);
        }
    }, [students, selectedStudentId]);

    const currentStudent = students.find(s => s.userId === selectedStudentId);

    const criteria = [
        { id: "c1", name: "Java Core", description: "Hiểu sâu về OOP", weight: 1.0 },
        { id: "c2", name: "Spring Boot", description: "Xây dựng REST API", weight: 1.2 },
        { id: "c3", name: "SQL", description: "Viết truy vấn, tối ưu index", weight: 1.0 }
    ];

    const [scores, setScores] = useState<Record<string, number>>({});
    const [comments, setComments] = useState<Record<string, string>>({});
    const [overallComment, setOverallComment] = useState("");
    const [isDirty, setIsDirty] = useState(false);

    const saveDraftMutation = useMutation({
        mutationFn: async () => {
            const scorePayload = Object.keys(scores).map(criteriaId => ({
                criterionId: criteriaId,
                score: scores[criteriaId],
                comment: comments[criteriaId] || ""
            }));

            if (evaluationId && evaluationId !== 'create') {
                await api.put(`/api/v1/evaluations/${evaluationId}`, {
                    overallComment, scores: scorePayload
                });
                return evaluationId;
            } else {
                const res = await api.post<any>('/api/v1/evaluations', {
                    templateId: "11111111-1111-1111-1111-111111111111",
                    userId: selectedStudentId,
                    context: 'INTERNSHIP',
                    overallComment,
                    scores: scorePayload
                });
                return res.data.data.id;
            }
        },
        onSuccess: (id) => {
            setIsDirty(false);
            if (!evaluationId || evaluationId === 'create') {
                navigate(`/mentor/evaluations/${id}`, { replace: true });
            } else {
                alert("Đã lưu nháp thành công!");
            }
        }
    });

    const submitMutation = useMutation({
        mutationFn: async (id: string) => {
            await api.post(`/api/v1/evaluations/${id}/submit`);
        },
        onSuccess: () => {
            alert("Gửi đánh giá thành công! Hệ thống đã gửi thông báo cho ứng viên.");
            queryClient.invalidateQueries({ queryKey: ['notifications-unread'] });
            navigate('/mentor/evaluations');
        },
        onError: (error: any) => {
            alert("Lỗi khi gửi đánh giá: " + (error.response?.data?.message || error.message));
        }
    });

    const handleSubmit = async () => {
        if (!selectedStudentId) {
            alert("Vui lòng chọn ứng viên trước khi gửi!");
            return;
        }
        if (window.confirm("Gửi phiếu xong sẽ KHÔNG THỂ SỬA. Bạn có chắc chắn muốn gửi?")) {
            try {
                const savedId = await saveDraftMutation.mutateAsync();
                if (savedId) {
                    await submitMutation.mutateAsync(savedId);
                }
            } catch (error) {
                alert("Quá trình gửi thất bại. Vui lòng thử lại.");
            }
        }
    };

    const updateScore = (id: string, val: number) => {
        setScores(prev => ({ ...prev, [id]: val }));
        setIsDirty(true);
    };
    const updateComment = (id: string, val: string) => {
        setComments(prev => ({ ...prev, [id]: val }));
        setIsDirty(true);
    };

    if (isLoadingStudents) return <div className="p-8 text-center">Đang tải danh sách ứng viên...</div>;

    return (
        <div className="container mx-auto py-8 px-4 max-w-3xl space-y-6">
            <div className="flex justify-between items-end">
                <div>
                    <h1 className="text-2xl font-bold">Nhập phiếu đánh giá</h1>
                    <p className="text-muted-foreground text-sm mt-1">
                        Ứng viên: <span className="font-semibold text-black">{currentStudent?.fullName || "Chưa chọn"}</span>
                    </p>
                </div>
            </div>

            <div className="bg-white p-4 rounded-xl border border-gray-200 shadow-sm flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
                <div className="flex items-center gap-3">
                    <div className="bg-red-50 p-2 rounded-lg">
                        <UserCircle className="w-5 h-5 text-red-600" />
                    </div>
                    <div>
                        <label className="text-sm font-semibold text-gray-700 block">Chọn ứng viên để đánh giá</label>
                    </div>
                </div>

                <div className="relative w-full sm:w-72">
                    <select
                        value={selectedStudentId}
                        onChange={(e) => setSelectedStudentId(e.target.value)}
                        className="w-full appearance-none bg-gray-50 border border-gray-300 text-gray-900 text-sm rounded-lg focus:ring-red-500 focus:border-red-500 block p-2.5 pr-8 font-medium cursor-pointer"
                    >
                        {students.map(student => (
                            <option key={student.userId} value={student.userId}>
                                {student.fullName} - {student.batchName}
                            </option>
                        ))}
                    </select>
                    <div className="pointer-events-none absolute inset-y-0 right-0 flex items-center px-2 text-gray-500">
                        <ChevronDown className="w-4 h-4" />
                    </div>
                </div>
            </div>

            <div className="space-y-8">
                {criteria.map((skill) => (
                    <div key={skill.id} className="space-y-3">
                        <div className="flex justify-between items-center">
                            <div>
                                <span className="font-semibold text-lg">{skill.name}</span>
                                <p className="text-sm text-gray-500">{skill.description}</p>
                            </div>
                            <span className="font-bold text-blue-600 text-xl">{scores[skill.id] ?? 0}/100</span>
                        </div>
                        <input
                            type="range" min="0" max="100" step="1"
                            value={scores[skill.id] ?? 0}
                            onChange={(e) => updateScore(skill.id, parseInt(e.target.value))}
                            className="w-full accent-blue-600 cursor-pointer"
                        />
                        <input
                            type="text" placeholder="Nhận xét cho tiêu chí này..."
                            className="w-full p-2 border rounded-md text-sm focus:outline-blue-500"
                            value={comments[skill.id] ?? ''}
                            onChange={(e) => updateComment(skill.id, e.target.value)}
                            onBlur={() => saveDraftMutation.mutate()}
                        />
                        <div className="h-px w-full bg-gray-200 mt-6" />
                    </div>
                ))}
            </div>

            <div className="space-y-2">
                <label className="font-semibold text-lg">Nhận xét chung</label>
                <textarea
                    className="w-full p-3 border rounded-md min-h-[100px] focus:outline-blue-500"
                    value={overallComment}
                    onChange={(e) => { setOverallComment(e.target.value); setIsDirty(true); }}
                    onBlur={() => saveDraftMutation.mutate()}
                />
            </div>

            <div className="flex justify-end gap-4 pt-4 border-t">
                <Button variant="outline" onClick={() => navigate(-1)}>Hủy</Button>
                <Button
                    variant="outline"
                    onClick={() => saveDraftMutation.mutate()}
                    disabled={!isDirty || saveDraftMutation.isPending}
                >
                    {saveDraftMutation.isPending ? <Loader2 className="w-4 h-4 mr-2 animate-spin" /> : <Save className="w-4 h-4 mr-2" />}
                    Lưu nháp
                </Button>
                <Button
                    onClick={handleSubmit}
                    disabled={submitMutation.isPending || saveDraftMutation.isPending}
                    className="bg-green-600 hover:bg-green-700 text-white"
                >
                    {submitMutation.isPending ? "Đang gửi..." : <><CheckCircle2 className="w-4 h-4 mr-2" /> Gửi đánh giá</>}
                </Button>
            </div>
        </div>
    );
}