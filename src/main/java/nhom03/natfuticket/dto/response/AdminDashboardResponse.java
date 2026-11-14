package nhom03.natfuticket.dto.response;

public record AdminDashboardResponse(
        long totalUsers,
        long activeUsers,
        long pendingEvents,
        long publishedEvents,
        AdminRevenueResponse month) {}
