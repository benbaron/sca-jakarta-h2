package org.nonprofitbookkeeping.model;

/**
 * Persisted user preferences and shell state.
 */
public record AppPreferencesState(UiThemePreference themePreference,
                                  boolean useNativeWindowDecorations,
                                  boolean rememberWindowState,
                                  UserPrivilegeLevel defaultPrivilege,
                                  CorrectionMethod correctionMethod,
                                  ClosedPeriodPolicy closedPeriodPolicy,
                                  boolean requireReopenReason,
                                  ReopenScope defaultReopenScope,
                                  boolean confirmEnteredTransactionDeletion,
                                  int periodStartDayOfMonth,
                                  boolean periodCloseEnabled)
{
    public AppPreferencesState
    {
        if (periodStartDayOfMonth < 1 || periodStartDayOfMonth > 28)
        {
            throw new IllegalArgumentException("periodStartDayOfMonth must be between 1 and 28");
        }
    }

    public AppPreferencesState(UiThemePreference themePreference,
                               boolean useNativeWindowDecorations,
                               boolean rememberWindowState,
                               UserPrivilegeLevel defaultPrivilege,
                               CorrectionMethod correctionMethod,
                               ClosedPeriodPolicy closedPeriodPolicy,
                               boolean requireReopenReason,
                               ReopenScope defaultReopenScope,
                               boolean confirmEnteredTransactionDeletion,
                               int periodStartDayOfMonth)
    {
        this(themePreference, useNativeWindowDecorations, rememberWindowState, defaultPrivilege, correctionMethod,
                closedPeriodPolicy, requireReopenReason, defaultReopenScope, confirmEnteredTransactionDeletion,
                periodStartDayOfMonth, false);
    }

    public AppPreferencesState(UiThemePreference themePreference,
                               boolean useNativeWindowDecorations,
                               boolean rememberWindowState,
                               UserPrivilegeLevel defaultPrivilege)
    {
        this(themePreference,
                useNativeWindowDecorations,
                rememberWindowState,
                defaultPrivilege,
                CorrectionMethod.DIRECT_EDIT,
                ClosedPeriodPolicy.WARN_AND_REOPEN,
                false,
                ReopenScope.UNTIL_MANUALLY_CLOSED,
                true,
                1);
    }
}
