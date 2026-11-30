package org.nonprofitbookkeeping.interchange.sclx;

/** An export failure with the business record that can be inspected. */
public final class SclxOwnershipFailure extends IllegalArgumentException
{
    public enum Target { OWNERSHIP, BANK_ACCOUNT, JOURNAL }

    private final Target target;
    private final Long recordId;

    SclxOwnershipFailure(String message, Target target, Long recordId)
    {
        super(message);
        this.target = target;
        this.recordId = recordId;
    }

    public Target target() { return target; }
    public Long recordId() { return recordId; }
}
