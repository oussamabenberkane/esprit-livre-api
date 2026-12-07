package com.oussamabenberkane.espritlivre.domain.enumeration;

/**
 * Admin triage state of a search term. A term with no stored state is {@link #NEW}.
 */
public enum SearchTermState {
    NEW,
    TO_ORDER,
    HANDLED,
    IGNORED,
}
