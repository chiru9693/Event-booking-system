package com.workshop.booking;

import com.workshop.booking.dto.AuthDtos.AuthResponse;
import com.workshop.booking.dto.AuthDtos.RegisterRequest;
import com.workshop.booking.dto.BookingDtos.*;
import com.workshop.booking.dto.EventDtos.CreateEventRequest;
import com.workshop.booking.dto.EventDtos.EventResponse;
import com.workshop.booking.dto.EventDtos.ReconcileResponse;
import com.workshop.booking.service.HoldExpiryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class BookingGuaranteesIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private HoldExpiryService holdExpiryService;

    private String registerAndGetToken(String name, String emailPrefix) {
        String email = emailPrefix + "-" + UUID.randomUUID() + "@example.com";
        ResponseEntity<AuthResponse> resp = restTemplate.postForEntity(
                "/api/auth/register",
                new RegisterRequest(name, email, "password123"),
                AuthResponse.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(resp.getBody()).isNotNull();
        return resp.getBody().token();
    }

    private HttpHeaders authHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private EventResponse createWorkshop(String token, String name, int capacity) {
        HttpEntity<CreateEventRequest> entity = new HttpEntity<>(
                new CreateEventRequest(name, capacity, "Hands-on session", "Ada Lovelace", "Room A", null),
                authHeaders(token)
        );
        ResponseEntity<EventResponse> resp = restTemplate.postForEntity("/api/events", entity, EventResponse.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(resp.getBody()).isNotNull();
        return resp.getBody();
    }

    private ReconcileResponse reconcile(String token, Long eventId) {
        ResponseEntity<ReconcileResponse> resp = restTemplate.exchange(
                "/api/events/" + eventId + "/reconcile",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders(token)),
                ReconcileResponse.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        return resp.getBody();
    }

    @Test
    void g1_noOversellUnderHeavyConcurrentSingleAndMultiSeatRushes() throws Exception {
        String organizerToken = registerAndGetToken("Organizer", "org-g1");
        EventResponse event = createWorkshop(organizerToken, "Distributed Systems Rush", 5);

        int threads = 25;
        List<String> userTokens = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            userTokens.add(registerAndGetToken("User " + i, "rush-" + i));
        }

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(threads);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);

        for (int i = 0; i < threads; i++) {
            final String token = userTokens.get(i);
            pool.submit(() -> {
                try {
                    startGate.await();
                    ResponseEntity<String> resp = restTemplate.postForEntity(
                            "/api/events/" + event.id() + "/holds",
                            new HttpEntity<>(new CreateHoldRequest(1), authHeaders(token)),
                            String.class
                    );
                    if (resp.getStatusCode() == HttpStatus.CREATED) {
                        successCount.incrementAndGet();
                    } else if (resp.getStatusCode() == HttpStatus.CONFLICT) {
                        conflictCount.incrementAndGet();
                    }
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneGate.countDown();
                }
            });
        }

        startGate.countDown();
        assertThat(doneGate.await(30, TimeUnit.SECONDS)).isTrue();
        pool.shutdownNow();

        assertThat(successCount.get()).isEqualTo(5);
        assertThat(conflictCount.get()).isEqualTo(20);

        ReconcileResponse rec = reconcile(organizerToken, event.id());
        assertThat(rec.reconciled()).isTrue();
        assertThat(rec.sumActiveHolds()).isEqualTo(5);
        assertThat(rec.available()).isEqualTo(0);

        // Multi-seat rush: 10 threads each requesting 2 seats on a 5-seat event -> at most 2 succeed (4 seats)
        EventResponse multiEvent = createWorkshop(organizerToken, "Group Seats Rush", 5);
        ExecutorService multiPool = Executors.newFixedThreadPool(10);
        CountDownLatch multiStart = new CountDownLatch(1);
        CountDownLatch multiDone = new CountDownLatch(10);
        AtomicInteger multiWins = new AtomicInteger(0);

        for (int i = 0; i < 10; i++) {
            final String token = userTokens.get(i);
            multiPool.submit(() -> {
                try {
                    multiStart.await();
                    ResponseEntity<String> resp = restTemplate.postForEntity(
                            "/api/events/" + multiEvent.id() + "/holds",
                            new HttpEntity<>(new CreateHoldRequest(2), authHeaders(token)),
                            String.class
                    );
                    if (resp.getStatusCode() == HttpStatus.CREATED) {
                        multiWins.incrementAndGet();
                    }
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                } finally {
                    multiDone.countDown();
                }
            });
        }
        multiStart.countDown();
        assertThat(multiDone.await(30, TimeUnit.SECONDS)).isTrue();
        multiPool.shutdownNow();

        assertThat(multiWins.get()).isEqualTo(2);
        ReconcileResponse multiRec = reconcile(organizerToken, multiEvent.id());
        assertThat(multiRec.reconciled()).isTrue();
        assertThat(multiRec.sumActiveHolds()).isEqualTo(4);
        assertThat(multiRec.available()).isEqualTo(1);
    }

    @Test
    void g2_expiredHoldsReleaseSeatsAutomatically() throws Exception {
        String userA = registerAndGetToken("Alice", "alice-g2");
        String userB = registerAndGetToken("Bob", "bob-g2");
        EventResponse event = createWorkshop(userA, "Quick TTL Workshop", 3);

        ResponseEntity<HoldResponse> holdResp = restTemplate.postForEntity(
                "/api/events/" + event.id() + "/holds",
                new HttpEntity<>(new CreateHoldRequest(3), authHeaders(userA)),
                HoldResponse.class
        );
        assertThat(holdResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Long holdId = Objects.requireNonNull(holdResp.getBody()).id();

        // While active, Bob cannot claim a seat
        ResponseEntity<String> blocked = restTemplate.postForEntity(
                "/api/events/" + event.id() + "/holds",
                new HttpEntity<>(new CreateHoldRequest(1), authHeaders(userB)),
                String.class
        );
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Wait past 2-second TTL
        Thread.sleep(2300);

        // Lazy expiry on GET /api/events/{id} releases the seats
        ResponseEntity<EventResponse> afterExpiry = restTemplate.exchange(
                "/api/events/" + event.id(),
                HttpMethod.GET,
                new HttpEntity<>(authHeaders(userB)),
                EventResponse.class
        );
        assertThat(afterExpiry.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(Objects.requireNonNull(afterExpiry.getBody()).available()).isEqualTo(3);
        assertThat(afterExpiry.getBody().activeHolds()).isEqualTo(0);

        // Alice can no longer confirm the expired hold
        HttpHeaders confirmHeaders = authHeaders(userA);
        confirmHeaders.set("Idempotency-Key", "expired-confirm-1");
        ResponseEntity<String> expiredConfirm = restTemplate.postForEntity(
                "/api/holds/" + holdId + "/confirm",
                new HttpEntity<>(confirmHeaders),
                String.class
        );
        assertThat(expiredConfirm.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Sweeper handles empty cleanly too, and Bob can now hold all 3 seats
        assertThat(holdExpiryService.expireAllExpiredHolds()).isZero();
        ResponseEntity<HoldResponse> bobHold = restTemplate.postForEntity(
                "/api/events/" + event.id() + "/holds",
                new HttpEntity<>(new CreateHoldRequest(3), authHeaders(userB)),
                HoldResponse.class
        );
        assertThat(bobHold.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void g3_confirmIsIdempotentAcrossSequentialAndConcurrentRetries() throws Exception {
        String user = registerAndGetToken("Charlie", "charlie-g3");
        EventResponse event = createWorkshop(user, "Idempotency Lab", 4);

        ResponseEntity<HoldResponse> holdResp = restTemplate.postForEntity(
                "/api/events/" + event.id() + "/holds",
                new HttpEntity<>(new CreateHoldRequest(2), authHeaders(user)),
                HoldResponse.class
        );
        Long holdId = Objects.requireNonNull(holdResp.getBody()).id();
        String idemKey = "confirm-" + UUID.randomUUID();

        // Concurrent duplicate confirms with same Idempotency-Key
        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<ResponseEntity<BookingResponse>>> futures = new ArrayList<>();

        for (int i = 0; i < 6; i++) {
            futures.add(pool.submit(() -> {
                gate.await();
                HttpHeaders headers = authHeaders(user);
                headers.set("Idempotency-Key", idemKey);
                return restTemplate.postForEntity(
                        "/api/holds/" + holdId + "/confirm",
                        new HttpEntity<>(headers),
                        BookingResponse.class
                );
            }));
        }
        gate.countDown();

        Set<Long> bookingIds = new HashSet<>();
        for (Future<ResponseEntity<BookingResponse>> f : futures) {
            ResponseEntity<BookingResponse> resp = f.get(15, TimeUnit.SECONDS);
            assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
            bookingIds.add(Objects.requireNonNull(resp.getBody()).id());
        }
        pool.shutdownNow();
        assertThat(bookingIds).hasSize(1);

        // Confirming the same hold with a DIFFERENT idempotency key is rejected
        HttpHeaders otherKeyHeaders = authHeaders(user);
        otherKeyHeaders.set("Idempotency-Key", "different-key-" + UUID.randomUUID());
        ResponseEntity<String> differentKeyResp = restTemplate.postForEntity(
                "/api/holds/" + holdId + "/confirm",
                new HttpEntity<>(otherKeyHeaders),
                String.class
        );
        assertThat(differentKeyResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Reusing idemKey on a second hold is also rejected
        ResponseEntity<HoldResponse> secondHold = restTemplate.postForEntity(
                "/api/events/" + event.id() + "/holds",
                new HttpEntity<>(new CreateHoldRequest(1), authHeaders(user)),
                HoldResponse.class
        );
        HttpHeaders reusedHeaders = authHeaders(user);
        reusedHeaders.set("Idempotency-Key", idemKey);
        ResponseEntity<String> reusedResp = restTemplate.postForEntity(
                "/api/holds/" + Objects.requireNonNull(secondHold.getBody()).id() + "/confirm",
                new HttpEntity<>(reusedHeaders),
                String.class
        );
        assertThat(reusedResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ReconcileResponse rec = reconcile(user, event.id());
        assertThat(rec.reconciled()).isTrue();
        assertThat(rec.sumConfirmedBookings()).isEqualTo(2);
        assertThat(rec.sumActiveHolds()).isEqualTo(1);
        assertThat(rec.available()).isEqualTo(1);
    }

    @Test
    void g4_and_g5_ownershipEnforcementAndExactReconciliation() {
        String alice = registerAndGetToken("Alice", "alice-g4");
        String bob = registerAndGetToken("Bob", "bob-g4");
        EventResponse event = createWorkshop(alice, "Security & Ledger Workshop", 10);

        // Alice holds 4 seats
        HoldResponse aliceHold = Objects.requireNonNull(restTemplate.postForEntity(
                "/api/events/" + event.id() + "/holds",
                new HttpEntity<>(new CreateHoldRequest(4), authHeaders(alice)),
                HoldResponse.class
        ).getBody());

        // Bob tries to confirm or cancel Alice's hold -> 403 Forbidden
        HttpHeaders bobConfirmHeaders = authHeaders(bob);
        bobConfirmHeaders.set("Idempotency-Key", "bob-steal-1");
        assertThat(restTemplate.postForEntity(
                "/api/holds/" + aliceHold.id() + "/confirm",
                new HttpEntity<>(bobConfirmHeaders),
                String.class
        ).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(restTemplate.postForEntity(
                "/api/holds/" + aliceHold.id() + "/cancel",
                new HttpEntity<>(authHeaders(bob)),
                String.class
        ).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Alice confirms her hold
        HttpHeaders aliceConfirmHeaders = authHeaders(alice);
        aliceConfirmHeaders.set("Idempotency-Key", "alice-confirm-1");
        BookingResponse aliceBooking = Objects.requireNonNull(restTemplate.postForEntity(
                "/api/holds/" + aliceHold.id() + "/confirm",
                new HttpEntity<>(aliceConfirmHeaders),
                BookingResponse.class
        ).getBody());

        // Bob tries to cancel Alice's booking -> 403 Forbidden
        assertThat(restTemplate.postForEntity(
                "/api/bookings/" + aliceBooking.id() + "/cancel",
                new HttpEntity<>(authHeaders(bob)),
                String.class
        ).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Bob's /api/my/bookings does not show Alice's hold or booking
        MyBookingsResponse bobMy = Objects.requireNonNull(restTemplate.exchange(
                "/api/my/bookings",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders(bob)),
                MyBookingsResponse.class
        ).getBody());
        assertThat(bobMy.holds()).isEmpty();
        assertThat(bobMy.bookings()).isEmpty();

        // Bob holds 3 and cancels twice (must not double-release)
        HoldResponse bobHold = Objects.requireNonNull(restTemplate.postForEntity(
                "/api/events/" + event.id() + "/holds",
                new HttpEntity<>(new CreateHoldRequest(3), authHeaders(bob)),
                HoldResponse.class
        ).getBody());
        restTemplate.postForEntity("/api/holds/" + bobHold.id() + "/cancel", new HttpEntity<>(authHeaders(bob)), HoldResponse.class);
        restTemplate.postForEntity("/api/holds/" + bobHold.id() + "/cancel", new HttpEntity<>(authHeaders(bob)), HoldResponse.class);

        // Alice cancels her booking twice (must not double-release)
        restTemplate.postForEntity("/api/bookings/" + aliceBooking.id() + "/cancel", new HttpEntity<>(authHeaders(alice)), BookingResponse.class);
        restTemplate.postForEntity("/api/bookings/" + aliceBooking.id() + "/cancel", new HttpEntity<>(authHeaders(alice)), BookingResponse.class);

        ReconcileResponse rec = reconcile(alice, event.id());
        assertThat(rec.reconciled()).isTrue();
        assertThat(rec.capacity()).isEqualTo(10);
        assertThat(rec.sumActiveHolds()).isZero();
        assertThat(rec.sumConfirmedBookings()).isZero();
        assertThat(rec.available()).isEqualTo(10);
    }
}
