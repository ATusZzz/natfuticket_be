package nhom03.natfuticket.dto.response;

public record CheckInProgressResponse(long validTickets, long checkedInTickets,
                                      long remainingTickets, int percentage) {
    public static CheckInProgressResponse of(Long validTickets, Long checkedInTickets) {
        long valid = validTickets == null ? 0 : validTickets;
        long checked = checkedInTickets == null ? 0 : checkedInTickets;
        return new CheckInProgressResponse(valid, checked, Math.max(0, valid - checked),
                valid == 0 ? 0 : (int) Math.round(checked * 100.0 / valid));
    }
}
