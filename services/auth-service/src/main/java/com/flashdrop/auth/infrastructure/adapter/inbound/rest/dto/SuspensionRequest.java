package com.flashdrop.auth.infrastructure.adapter.inbound.rest.dto;

/** Cuerpo de suspend y reactivate: el motivo (10 a 500 caracteres) se valida en el caso de uso. */
public record SuspensionRequest(String reason) {
}
