package model;

/**
 * A friend link between two students ("Study Sparks"). It starts as PENDING when one student
 * sends a request and becomes ACCEPTED when the other student accepts it.
 * The friend streak itself is not stored: it is calculated from both students' daily activity.
 */
public class Friendship {
    public static final String PENDING = "PENDING";
    public static final String ACCEPTED = "ACCEPTED";

    private final String requestId;
    private final String requesterId;
    private final String addresseeId;
    private String status;
    private final String createdDate;
    private String acceptedDate = "";

    public Friendship(String requestId, String requesterId, String addresseeId, String status, String createdDate,
                      String acceptedDate) {
        this(requestId, requesterId, addresseeId, status, createdDate);
        this.acceptedDate = acceptedDate == null ? "" : acceptedDate;
    }

    public Friendship(String requestId, String requesterId, String addresseeId, String status, String createdDate) {
        if (requesterId == null || addresseeId == null || requesterId.trim().isEmpty() || addresseeId.trim().isEmpty()) {
            throw new IllegalArgumentException("Both student IDs are required.");
        }
        if (requesterId.trim().equalsIgnoreCase(addresseeId.trim())) {
            throw new IllegalArgumentException("You cannot add yourself as a friend.");
        }
        this.requestId = requestId;
        this.requesterId = requesterId.trim().toUpperCase();
        this.addresseeId = addresseeId.trim().toUpperCase();
        setStatus(status);
        this.createdDate = createdDate == null ? "" : createdDate;
    }

    public String getRequestId() { return requestId; }
    public String getRequesterId() { return requesterId; }
    public String getAddresseeId() { return addresseeId; }
    public String getStatus() { return status; }
    public String getCreatedDate() { return createdDate; }

    public boolean isAccepted() { return ACCEPTED.equals(status); }

    /** Date (yyyy-MM-dd) the request was accepted; the shared streak only counts days from then on. */
    public String getAcceptedDate() { return acceptedDate; }

    /** Marks the request as accepted on the given date. */
    public void accept(String date) {
        status = ACCEPTED;
        acceptedDate = date;
    }

    public void setStatus(String status) {
        if (!PENDING.equals(status) && !ACCEPTED.equals(status)) {
            throw new IllegalArgumentException("Friend status must be PENDING or ACCEPTED.");
        }
        this.status = status;
    }

    /** True when this link involves the given student on either side. */
    public boolean involves(String studentId) {
        return requesterId.equalsIgnoreCase(studentId) || addresseeId.equalsIgnoreCase(studentId);
    }

    /** The other student in this link. */
    public String otherStudent(String studentId) {
        return requesterId.equalsIgnoreCase(studentId) ? addresseeId : requesterId;
    }

    /** True when the link joins exactly these two students, in either direction. */
    public boolean connects(String a, String b) {
        return (requesterId.equalsIgnoreCase(a) && addresseeId.equalsIgnoreCase(b))
                || (requesterId.equalsIgnoreCase(b) && addresseeId.equalsIgnoreCase(a));
    }
}
