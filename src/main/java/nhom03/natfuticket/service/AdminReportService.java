package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.AdminRevenueRequest;
import nhom03.natfuticket.dto.response.AdminDashboardResponse;
import nhom03.natfuticket.dto.response.AdminRevenueResponse;

public interface AdminReportService {
    AdminRevenueResponse revenue(AdminRevenueRequest request);

    AdminDashboardResponse dashboard();
}
