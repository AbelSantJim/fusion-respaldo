package com.example.backend.notificaciones.service;

import java.time.LocalDate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.backend.notificaciones.model.CategoriaNotificacion;

/**
 * Envíos programados de los correos de SIGEPA. Solo se registran con NOTIFICACIONES_HABILITADA=true, para que una copia
 * local o de pruebas no mande correos. El programador ya está activo en BackendApplication (@EnableScheduling).
 */
@Component
@ConditionalOnProperty(name = "notificaciones.habilitada", havingValue = "true")
public class NotificacionesProgramadas {

    private static final Logger log = LoggerFactory.getLogger(NotificacionesProgramadas.class);

    private final NotificacionService servicio;

    public NotificacionesProgramadas(NotificacionService servicio) {
        this.servicio = servicio;
    }

    /** Lunes a viernes; los días inhábiles (dia_inhabil) no sale. */
    @Scheduled(cron = "${notificaciones.cron.sanciones:0 0 7 * * MON-FRI}")
    public void resumenSanciones() {
        try {
            if (!servicio.esDiaHabil(LocalDate.now())) {
                log.info("Resumen de sanciones omitido: hoy es día inhábil");
                return;
            }
            servicio.enviarProgramado(CategoriaNotificacion.SANCIONES, null);
        } catch (RuntimeException ex) {
            log.error("El resumen diario de sanciones falló", ex);
        }
    }

    /** Lunes. Sale aunque el lunes sea inhábil: si no, esa semana no habría aviso. */
    @Scheduled(cron = "${notificaciones.cron.consumo:0 0 7 * * MON}")
    public void resumenConsumoContratos() {
        try {
            servicio.enviarProgramado(CategoriaNotificacion.CONSUMO_CONTRATOS, null);
        } catch (RuntimeException ex) {
            log.error("El resumen semanal de consumo de contratos falló", ex);
        }
    }

    /** Lunes: contratos con rescision.faltas_aviso faltas sancionadas o más. */
    @Scheduled(cron = "${notificaciones.cron.rescision:0 5 7 * * MON}")
    public void resumenRescisionContratos() {
        try {
            servicio.enviarProgramado(CategoriaNotificacion.RESCISION_CONTRATOS, null);
        } catch (RuntimeException ex) {
            log.error("El resumen semanal de contratos y sus rescisiones falló", ex);
        }
    }
}
