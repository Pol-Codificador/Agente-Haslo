"""Nombres de producto para las capacidades reales del agente de Haslo."""
LABELS = {
    "get_classroom_pending": ("Tareas de Classroom", "Académicas"),
    "get_dutic_events": ("Calendario DUTIC", "Académicas"),
    "get_calendar_schedule": ("Agenda de Google", "Académicas"),
    "create_calendar_event": ("Agendar un evento", "Académicas"),
    "analyze_pdf_with_gemini": ("Analizar un PDF", "Académicas"),
    "download_classroom_attachment": ("Descargar materiales", "Académicas"),
    "summarize_youtube_video": ("Resumir un video", "Académicas"),
    "create_google_doc_in_brave": ("Crear documento en Google", "Archivos"),
    "create_vortex_project": ("Crear un proyecto", "Archivos"),
    "write_project_file": ("Escribir archivo del proyecto", "Archivos"),
    "read_local_pdf_or_file": ("Leer un archivo", "Archivos"),
    "deep_search_in_files": ("Buscar en documentos", "Archivos"),
    "list_recent_downloads": ("Descargas recientes", "Archivos"),
    "verify_file": ("Verificar un archivo", "Archivos"),
    "wait_for_new_download": ("Esperar una descarga", "Archivos"),
    "organize_or_inspect_folder": ("Organizar una carpeta", "Archivos"),
    "send_file_to_whatsapp": ("Enviar un archivo por WhatsApp", "Archivos"),
    "build_with_heavy_web_ai": ("Generar con IA web", "Archivos"),
    "run_claude_code_task": ("Tarea con asistente de código", "Archivos"),
    "git_project_manager": ("Administrar repositorio Git", "Archivos"),
    "take_screenshot": ("Capturar pantalla", "Computadora"),
    "get_system_status": ("Estado de la computadora", "Computadora"),
    "open_application_or_url": ("Abrir aplicación o enlace", "Computadora"),
    "control_app_window": ("Controlar una ventana", "Computadora"),
    "gui_click_and_type": ("Interactuar con una aplicación", "Computadora"),
    "browse_and_capture": ("Consultar una página pública", "Computadora"),
    "open_and_automate_brave_service": ("Navegar con tu sesión", "Computadora"),
    "ask_web_ai_in_brave": ("Consultar IA en el navegador", "Computadora"),
    "media_control": ("Control multimedia", "Computadora"),
    "pc_clipboard_and_voice": ("Portapapeles y voz", "Computadora"),
    "webcam_security_snapshot": ("Captura de cámara", "Computadora"),
    "run_terminal_command": ("Ejecutar un comando", "Computadora"),
    "save_to_second_brain": ("Guardar una nota", "Memoria"),
    "search_second_brain": ("Buscar en memoria", "Memoria"),
    "set_pc_or_task_alert": ("Crear automatización", "Automatizaciones"),
    "activate_workspace_mode": ("Activar entorno de trabajo", "Automatizaciones"),
}


def catalog(functions):
    result = []
    seen = set()
    for function in functions:
        name = function.__name__
        if name in seen or name not in LABELS:
            continue
        seen.add(name)
        title, category = LABELS[name]
        result.append({"id": name, "title": title, "category": category,
                       "description": "Solicita esta capacidad desde tu conversación.",
                       "prompt": f"Quiero usar «{title}». Pregúntame los datos necesarios antes de ejecutarla.",
                       "glyph": ""})
    return sorted(result, key=lambda item: (item["category"], item["title"]))
