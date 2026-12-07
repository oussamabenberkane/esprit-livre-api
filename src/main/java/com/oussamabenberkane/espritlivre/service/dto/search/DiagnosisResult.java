package com.oussamabenberkane.espritlivre.service.dto.search;

/** @param suggestion the catalogue entry the term probably meant; {@code null} unless {@link Diagnosis#TYPO} */
public record DiagnosisResult(Diagnosis diagnosis, CatalogMatch suggestion) {}
