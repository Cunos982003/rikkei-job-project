import axios from 'axios';

// Tạo instance axios trỏ tới API Gateway của bạn (mặc định 8080)
export const api = axios.create({
    baseURL: import.meta.env.VITE_API_URL || 'http://localhost:8080',
    headers: {
        'Content-Type': 'application/json',
    },
});

// Đính kèm Token vào mỗi request (nếu có)
api.interceptors.request.use((config) => {
    const token = localStorage.getItem('access_token'); // Hoặc biến lưu token trong memory của bạn
    if (token) {
        config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
});

export default api;