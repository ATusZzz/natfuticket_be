package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.TicketType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

import java.util.Optional;

public interface TicketTypeRepository extends JpaRepository<TicketType, Long> {

    @Modifying
    @Query(value = "DELETE FROM map_zones WHERE event_id = :eventId", nativeQuery = true)
    void deleteZonesByEventId(@Param("eventId") Long eventId);

    @Modifying
    @Query(value = "INSERT INTO map_zones (event_id, map_image_id, ticket_type_id, shape, display_order) VALUES (:eventId, :imageId, :ticketId, CAST(:shape AS jsonb), :position)", nativeQuery = true)
    void insertZone(@Param("eventId") Long eventId, @Param("imageId") Long imageId,
                    @Param("ticketId") Long ticketId, @Param("shape") String shape,
                    @Param("position") int position);

    @Modifying
    @Query(
            value =
                    "UPDATE ticket_types SET"
                        + " reserved_quantity=reserved_quantity-:quantity,sold_quantity=sold_quantity+:quantity"
                        + " WHERE ticket_type_id=:id AND reserved_quantity>=:quantity",
            nativeQuery = true)
    int sellReserved(long id, int quantity);

    @Modifying
    @Query(
            value =
                    "UPDATE ticket_types SET sold_quantity=sold_quantity+:quantity WHERE"
                        + " ticket_type_id=:id AND"
                        + " total_quantity-sold_quantity-reserved_quantity>=:quantity",
            nativeQuery = true)
    int sellAvailable(long id, int quantity);

    @Query("""
            SELECT s.showId AS showId,
                   s.showName AS showName,
                   s.startTime AS showStartTime,
                   v.name AS venueName,
                   t.ticketTypeId AS ticketTypeId,
                   t.name AS ticketTypeName,
                   t.totalQuantity AS totalQuantity,
                   t.soldQuantity AS soldQuantity,
                   t.saleStartAt AS saleStartAt,
                   t.saleEndAt AS saleEndAt,
                   CAST(t.reservedQuantity AS long) AS heldQuantity
            FROM TicketType t
            JOIN t.show s
            JOIN s.venue v
            WHERE s.event.eventId = :eventId
            ORDER BY s.startTime ASC, s.showId ASC, t.ticketTypeId ASC
            """)
    List<TicketTypeQuantityRow> findTicketQuantitiesByEventId(
            @Param("eventId") Long eventId
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM TicketType t
            WHERE t.show.showId IN (SELECT s.showId FROM Show s WHERE s.event.eventId = :eventId)
            """)
    void deleteAllByEventId(@Param("eventId") Long eventId);

    @Query(value =
                    """
            SELECT ticket_type_id AS "id",show_id AS "showId",name,price,total_quantity-sold_quantity-reserved_quantity AS "available",max_per_order AS "maxPerOrder",to_char(sale_start_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "saleStart",to_char(sale_end_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "saleEnd"
            FROM ticket_types WHERE ticket_type_id=:id FOR UPDATE
""", nativeQuery = true)
    Optional<BookingStockRow> findStockRow(@Param("id") long id);

    @Modifying
    @Query(value =
                    """
            UPDATE ticket_types SET reserved_quantity=reserved_quantity+:quantity WHERE ticket_type_id=:id
""", nativeQuery = true)
    int changeReserved(@Param("id") long id, @Param("quantity") int quantity);
}
