package com.exemplo.app.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.web.filter.OncePerRequestFilter;

/** Recusa com 413 o corpo acima de 64 KB, ou de 256 KB só ao propor regras, que vêm inteiras. Quando o tamanho não vem no cabeçalho, lê só até o limite para saber. */
class TamanhoDoCorpo extends OncePerRequestFilter {

    static final int LIMITE = 64 * 1024;
    private static final int LIMITE_DAS_REGRAS = 256 * 1024;
    private static final String PROPOR_REGRAS = "/api/regras/propostas";

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain resto) throws ServletException, IOException {
        int limite = PROPOR_REGRAS.equals(pedido.getRequestURI()) ? LIMITE_DAS_REGRAS : LIMITE;
        if (pedido.getContentLengthLong() > limite) {
            recusa(resposta, limite);
        } else if (pedido.getContentLengthLong() < 0 && pedido.getHeader("Transfer-Encoding") != null) {
            byte[] corpo = pedido.getInputStream().readNBytes(limite + 1);
            if (corpo.length > limite) {
                recusa(resposta, limite);
            } else {
                resto.doFilter(new JaLido(pedido, corpo), resposta);
            }
        } else {
            resto.doFilter(pedido, resposta);
        }
    }

    private static void recusa(HttpServletResponse resposta, int limite) throws IOException {
        resposta.setStatus(413);
        resposta.setContentType("application/problem+json");
        resposta.setCharacterEncoding("UTF-8");
        resposta.getWriter().write("{\"status\":413,\"title\":\"Corpo grande demais\",\"detail\":\"O limite é " + limite / 1024 + " KB.\"}");
    }

    private static final class JaLido extends HttpServletRequestWrapper {

        private final byte[] corpo;

        JaLido(HttpServletRequest pedido, byte[] corpo) {
            super(pedido);
            this.corpo = corpo;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream bytes = new ByteArrayInputStream(corpo);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return bytes.read();
                }

                @Override
                public boolean isFinished() {
                    return bytes.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener ouvinte) {
                    throw new UnsupportedOperationException("o corpo já foi lido inteiro");
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
