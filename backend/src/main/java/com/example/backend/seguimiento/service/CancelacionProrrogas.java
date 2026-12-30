package com.example.backend.seguimiento.service;

import java.time.LocalDate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Registra como canceladas las órdenes de suministro cuya prórroga se acabó sin que llegaran completas (categoría
 * «Excedió la prórroga de tiempo adicional», 30/12/2026). No cancela al día siguiente del vencimiento: deja un día de
 * margen (ServicioSanciones.DIAS_MARGEN_PRORROGA) para que Almacén capture en Intelisis lo que llegó el último día, y
 * espera a que se lea Intelisis después de ese margen (ServicioSanciones.corteProrrogas). Así una sincronización fallida
 * o una captura tardía no dejan como excedida una orden que sí llegó a tiempo. Corre al arrancar y cada hora (minuto 5),
 * para registrar en cuanto haya una lectura correcta. Desde ese corte ServicioSanciones ya las trata como canceladas:
 * esto deja la decisión en la base, para el historial, la rescisión y los oficios.
 */
@Component
public class CancelacionProrrogas {

    private static final Logger log = LoggerFactory.getLogger(CancelacionProrrogas.class);

    private final SeguimientoService seguimiento;

    public CancelacionProrrogas(SeguimientoService seguimiento) {
        this.seguimiento = seguimiento;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void alArrancar() {
        registrar();
    }

    @Scheduled(cron = "${sanciones.prorrogas.cron:0 5 * * * *}")
    public void registrar() {
        try {
            int n = seguimiento.cancelarProrrogasExcedidas(LocalDate.now());
            if (n > 0) {
                log.info("Sanciones: {} orden(es) de suministro canceladas por exceder la prórroga", n);
            }
        } catch (RuntimeException e) {
            log.error("Sanciones: no se pudieron registrar las órdenes que excedieron la prórroga", e);
        }
    }
}
