package com.exemplo.app.service;

import com.exemplo.app.client.Assinatura;
import org.springframework.stereotype.Service;

@Service
public class ProvaService {

    private final Assinatura assinatura;

    ProvaService(Assinatura assinatura) {
        this.assinatura = assinatura;
    }

    public String chavesPublicas() {
        return assinatura.chavesPublicas();
    }
}
