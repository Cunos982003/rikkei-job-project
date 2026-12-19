import { useState } from "react";
import { ChevronDown, MapPin, Phone } from "lucide-react";
import { cn } from "../../utils/cn";

const CAMPUSES = [
  {
    name: "Cơ sở 1",
    address: "HPC Landmark - 105 Tô Hiệu, Hà Đông, Hà Nội",
    phone: "0862 069 233",
  },
  {
    name: "Cơ sở 2",
    address: "HPC Landmark - 105 Tô Hiệu, Hà Đông, Hà Nội",
    phone: "0862 069 233",
  },
  {
    name: "Cơ sở 3",
    address: "Tầng 12, Tòa nhà Đảm Bảo An Toàn Hàng Hải phía Nam, Số 42 đường Tự Cường, phường 4, Tân Bình, TP HCM",
    phone: "0862 069 233",
  },
  {
    name: "Cơ sở 4",
    address: "Tầng 4, Tòa Ricco, số 363 Nguyễn Hữu Thọ, phường Khuê Trung, quận Cẩm Lệ, Đà Nẵng",
    phone: "0904 694 869",
  },
  {
    name: "Cơ sở 5",
    address: "Tầng 3, toà TSA Building, Số 77 Lê Trung Nghĩa, Phường 12, Tân Bình, Thành phố Hồ Chí Minh",
    phone: "0962 703 893",
  },
  {
    name: "Cơ sở Fukuoka",
    address: "Tokan Fukuoka 2nd Building 417 Hiecho 1-chome-18, Hakata-ku, Fukuoka, Japan",
    phone: "0904 694 869",
  },
  {
    name: "Cơ sở PTIT Hà Nội",
    address: "Học viện Công nghệ Bưu chính viễn thông, Km10, đường Nguyễn Trãi, Hà Đông, Hà Nội",
    phone: "0862 069 233",
  },
  {
    name: "Cơ sở PTIT Hồ Chí Minh",
    address: "Học viện Công nghệ Bưu chính viễn thông, 97 Man Thiện, Phường Hiệp Phú, Thủ Đức, TP HCM",
    phone: "0962 703 893",
  },
];

export function Footer() {
  const [isExpanded, setIsExpanded] = useState(false);

  return (
    <footer className="w-full mt-auto border-t border-border bg-surface/95">
      {/* Thanh Footer gọn mặc định (~48px) giúp không kéo dài trang */}
      <div className="max-w-[1600px] mx-auto px-3 sm:px-4 lg:px-5 py-3 flex flex-wrap items-center justify-between gap-2 text-xs text-muted">
        <div className="flex items-center gap-2 min-w-0">
          <span className="font-bold text-foreground whitespace-nowrap">
            Rikkei <span className="text-primary">Jobs</span>
          </span>
          <span className="hidden sm:inline text-border">•</span>
          <span className="hidden sm:inline truncate">
            Nền tảng Kết nối Việc làm &amp; Xác thực Năng lực IT
          </span>
        </div>

        <div className="flex items-center gap-2 sm:gap-3">
          <a
            href="tel:0862069233"
            className="inline-flex items-center gap-1.5 text-xs font-medium text-muted hover:text-primary transition-colors whitespace-nowrap"
          >
            <Phone className="w-3.5 h-3.5 text-primary shrink-0" />
            <span>0862 069 233</span>
          </a>

          <button
            type="button"
            aria-expanded={isExpanded}
            onClick={() => setIsExpanded((prev) => !prev)}
            className="inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg text-xs font-semibold text-foreground bg-background hover:bg-primary-light hover:text-primary border border-border transition-colors cursor-pointer whitespace-nowrap"
          >
            <MapPin className="w-3.5 h-3.5 text-primary shrink-0" />
            <span>Hệ thống 8 cơ sở</span>
            <ChevronDown
              className={cn(
                "w-3.5 h-3.5 text-muted transition-transform duration-200",
                isExpanded && "rotate-180 text-primary"
              )}
            />
          </button>
        </div>
      </div>

      {/* Danh sách 8 cơ sở chỉ mở khi người dùng bấm xem */}
      {isExpanded && (
        <div className="border-t border-border-subtle bg-gradient-to-r from-primary-600 via-primary to-primary-600">
          <div className="max-w-[1600px] mx-auto px-3 sm:px-4 lg:px-5 py-5">
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
              {CAMPUSES.map((campus) => (
                <div
                  key={campus.name}
                  className="flex flex-col p-3 rounded-xl bg-white/10 hover:bg-white/15 border border-white/15 transition-colors"
                >
                  <h3 className="text-xs font-bold text-white mb-1.5 flex items-center gap-1.5">
                    <span className="w-1.5 h-1.5 rounded-full bg-amber-300 shrink-0" />
                    <span>{campus.name}</span>
                  </h3>

                  <div className="flex items-start gap-1.5 mb-2 text-white/90">
                    <MapPin className="w-3.5 h-3.5 shrink-0 mt-0.5 text-white/75" />
                    <p className="text-[11px] leading-snug">{campus.address}</p>
                  </div>

                  <a
                    href={`tel:${campus.phone.replace(/\s+/g, "")}`}
                    className="inline-flex items-center gap-1.5 text-[11px] font-semibold text-white/95 hover:text-amber-200 mt-auto transition-colors"
                  >
                    <Phone className="w-3.5 h-3.5 shrink-0 text-white/75" />
                    <span>{campus.phone}</span>
                  </a>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}
    </footer>
  );
}
