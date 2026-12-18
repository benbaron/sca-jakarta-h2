package org.nonprofitbookkeeping.service;

/** Identifies the selection and saved configuration involved in a rejected operation. */
public interface ConfigurationFailure
{
    enum Kind { ACCOUNT, FUND }

    record Reference(Kind kind, Long id, String field) {}

    Reference reference();

    final class State extends IllegalStateException implements ConfigurationFailure
    {
        private final Reference reference;

        public State(Kind kind, Long id, String field, String message)
        {
            super(message);
            reference = new Reference(kind, id, field);
        }

        @Override public Reference reference() { return reference; }
    }

    final class Selection extends IllegalArgumentException implements ConfigurationFailure
    {
        private final Reference reference;

        public Selection(Kind kind, Long id, String field, String message)
        {
            super(message);
            reference = new Reference(kind, id, field);
        }

        @Override public Reference reference() { return reference; }
    }

    final class Posting extends PostingException implements ConfigurationFailure
    {
        private final Reference reference;

        public Posting(Long accountId, String field, String message)
        {
            super(message);
            reference = new Reference(Kind.ACCOUNT, accountId, field);
        }

        @Override public Reference reference() { return reference; }
    }
}
