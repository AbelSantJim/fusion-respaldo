-- Documentos en Word de la rescisión de contratos (formatos de Farmacia, 29/12/2026): la solicitud de rescisión a
-- Recursos Materiales, el acta circunstanciada de hechos y el oficio de entrega a Recursos Materiales. Ver
-- docs/bitacora-fusion-bd.md. Compatible con SQL Server 2012.
--
-- Solo agrega filas a sancion_parametro (V96): los textos que la plataforma sugiere y Farmacia ajusta antes de
-- descargar. Las firmas son NOMBRE|renglón del cargo|renglón del cargo; en los demás, | separa renglones.
-- El número de oficio y el lugar se toman de oficio.prefijo y oficio.lugar (V100).

INSERT INTO sancion_parametro (clave, valor, descripcion) VALUES
    ('rescision_solicitud.asunto', 'Solicitud de rescisión de contrato', N'Asunto de la solicitud de rescisión'),
    ('rescision_solicitud.destinatario_nombre', 'LIC. CARLOS EDUARDO LUCAS PEREZ.',
     N'Destinatario de la solicitud de rescisión (Recursos Materiales)'),
    ('rescision_solicitud.destinatario_cargo', 'SUBDIRECTOR DE RECURSOS MATERIALES',
     N'Cargo del destinatario de la solicitud; cada | es un renglón'),
    ('rescision_solicitud.descripcion_contrato',
     'contrato abierto para la adquisición consolidada de medicamentos y materiales de curación e insumos para la salud para el ejercicio fiscal {ejercicio}',
     N'Cómo se nombra el contrato en la solicitud; {ejercicio} = ejercicio del contrato'),
    ('rescision_solicitud.correo_rm', 'mtorreshraeo@gmail.com',
     N'Correo de Recursos Materiales desde el que se envían las órdenes de suministro'),
    ('rescision_solicitud.firma1', 'DR. MARCO ANTONIO MARTINEZ|DIRECTOR MÉDICO', N'Firma 1 de la solicitud (arriba a la izquierda)'),
    ('rescision_solicitud.firma2', 'DRA. NANCY JEANETT HERRERA VÁSQUEZ|DIRECTORA DE OPERACIONES',
     N'Firma 2 de la solicitud (arriba a la derecha)'),
    ('rescision_solicitud.firma3',
     'DR. HERMES ALAIN MARTÍNEZ LÓPEZ.|SUBDIRECTOR DE SERVICIOS AUXILIARES DIAGNÓSTICO Y TRATAMIENTO',
     N'Firma 3 de la solicitud (abajo a la izquierda)'),
    ('rescision_solicitud.firma4',
     'L.F. IRVIN SANCHEZ RODRIGUEZ|JEFE DE FARMACIA DEL|HOSPITAL REGIONAL DE ALTA ESPECIALIDAD DE OAXACA',
     N'Firma 4 de la solicitud (abajo a la derecha)'),
    ('rescision_acta.ciudad', 'Oaxaca de Juárez, Oaxaca', N'Ciudad en que se levanta el acta'),
    ('rescision_acta.instalaciones', 'HOSPITAL REGIONAL DE ALTA ESPECIALIDAD DE OAXACA',
     N'Instalaciones en que se reúnen'),
    ('rescision_acta.domicilio', 'la calle de Aldama s/n, San Bartolo Coyotepec, Oaxaca', N'Domicilio de las instalaciones'),
    ('rescision_acta.hora_inicio', '14:00', N'Hora en que se abre el acta (HH:mm)'),
    ('rescision_acta.hora_fin', '15:00', N'Hora en que se cierra el acta (HH:mm)'),
    ('rescision_acta.firma1',
     'DR. HERMES ALAÍN MARTÍNEZ LÓPEZ|SUBDIRECTOR DE SERVICIOS AUXILIARES DE DIAGNÓSTICO Y TRATAMIENTO',
     N'Quien preside el acta: se nombra primero y firma al centro, abajo'),
    ('rescision_acta.firma2', 'L.F. IRVIN SÁNCHEZ RODRÍGUEZ|JEFE DE FARMACIA', N'Firma 2 del acta (a la izquierda)'),
    ('rescision_acta.firma3', 'QFB LLURIANA JUAREZ TRANI|ENCARGADA DEL ALMACÉN DE MEDICAMENTOS FARMACIA',
     N'Firma 3 del acta (a la derecha)'),
    ('rescision_entrega.asunto', 'ENTREGA DEL OFICIO PARA LA RESCISIÓN DE CONTRATO.', N'Asunto del oficio de entrega a RM'),
    ('rescision_entrega.destinatario_nombre', 'LIC. CARLOS EDUARDO LUCAS PÉREZ', N'Destinatario del oficio de entrega'),
    ('rescision_entrega.destinatario_cargo', 'SUBDIRECCIÓN DE RECURSOS MATERIALES',
     N'Cargo del destinatario del oficio de entrega; cada | es un renglón'),
    ('rescision_entrega.saludo', 'Estimado Lic. Carlos Eduardo Lucas Pérez', N'Saludo al inicio del oficio de entrega'),
    ('rescision_entrega.firma1',
     'L.F. MARIA DEL PILAR CASTILLO HERNÁNDEZ|SUBJEFE DEL SERVICIO DE FARMACIA HOSPITALARIA|HOSPITAL REGIONAL DE ALTA ESPECIALIDAD DE OAXACA',
     N'Quien firma el oficio de entrega'),
    ('rescision_entrega.ccp',
     'Dra. Nancy Jeanette Herrera Vázquez.- Directora de operaciones|Dr. Marco Antonio Martínez.- Director Médico|Dr. Hermes Alain Martínez López.- Subdirector de Servicios Auxiliares de Diagnóstico y Tratamiento|Minutario',
     N'Con copia para (oficio de entrega); cada | es un renglón');
