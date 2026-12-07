package com.oussamabenberkane.espritlivre.service.dto.search;

/** Why a search returned nothing: a misspelling of something we sell, a missing book, or noise. */
public enum Diagnosis {
    TYPO,
    MISSING,
    NOISE,
}
