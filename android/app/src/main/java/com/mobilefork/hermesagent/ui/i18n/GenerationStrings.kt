package com.mobilefork.hermesagent.ui.i18n

/** The words of how a model answers, by key. */
internal fun settingsGenerationText(language: AppLanguage, key: String): String {
    return when (key) {
        "context_budget" -> when (language) {
            AppLanguage.CHINESE -> "上下文预算（模型和 RAM 可能限制；Turbo3 仅用于实验性 GGUF）"
            AppLanguage.SPANISH -> "Contexto solicitado (limitado por modelo/RAM; Turbo3 solo GGUF experimental)"
            AppLanguage.GERMAN -> "Kontextbudget (Modell/RAM begrenzen; Turbo3 nur experimentelles GGUF)"
            AppLanguage.PORTUGUESE -> "Contexto solicitado (modelo/RAM podem limitar; Turbo3 só GGUF experimental)"
            AppLanguage.FRENCH -> "Budget de contexte (limité par modèle/RAM ; Turbo3 pour GGUF expérimental)"
            AppLanguage.ENGLISH -> "Context budget (model/RAM may limit it; Turbo3 is experimental GGUF only)"
        }
        "cpu_threads" -> when (language) {
            AppLanguage.CHINESE -> "GGUF CPU 线程"
            AppLanguage.SPANISH -> "Hilos CPU para GGUF"
            AppLanguage.GERMAN -> "GGUF-CPU-Threads"
            AppLanguage.PORTUGUESE -> "Threads CPU para GGUF"
            AppLanguage.FRENCH -> "Threads CPU GGUF"
            AppLanguage.ENGLISH -> "GGUF CPU threads"
        }

        "configurations" -> when (language) {
            AppLanguage.CHINESE -> "配置"
            AppLanguage.SPANISH -> "Configuraciones"
            AppLanguage.GERMAN -> "Konfigurationen"
            AppLanguage.PORTUGUESE -> "Configurações"
            AppLanguage.FRENCH -> "Configurations"
            AppLanguage.ENGLISH -> "Configurations"
        }
        "model_configs" -> when (language) {
            AppLanguage.CHINESE -> "模型配置"
            AppLanguage.SPANISH -> "Config. modelo"
            AppLanguage.GERMAN -> "Modellkonfig."
            AppLanguage.PORTUGUESE -> "Config. modelo"
            AppLanguage.FRENCH -> "Config. modèle"
            AppLanguage.ENGLISH -> "Model configs"
        }
        "system_prompt" -> when (language) {
            AppLanguage.CHINESE -> "系统提示词"
            AppLanguage.SPANISH -> "Prompt del sistema"
            AppLanguage.GERMAN -> "Systemprompt"
            AppLanguage.PORTUGUESE -> "Prompt do sistema"
            AppLanguage.FRENCH -> "Prompt système"
            AppLanguage.ENGLISH -> "System prompt"
        }
        "tool_guidance" -> when (language) {
            AppLanguage.CHINESE -> "工具指导"
            AppLanguage.SPANISH -> "Guía de herramientas"
            AppLanguage.GERMAN -> "Werkzeugführung"
            AppLanguage.PORTUGUESE -> "Guia de ferramentas"
            AppLanguage.FRENCH -> "Guide des outils"
            AppLanguage.ENGLISH -> "Tool guidance"
        }
        "tool_guidance_description" -> when (language) {
            AppLanguage.CHINESE -> "选择本地模型在每次请求前接收多少经过整理的工具名称和参数结构。"
            AppLanguage.SPANISH -> "Elige cuántos nombres y esquemas de herramientas seleccionados recibe el modelo local antes de cada solicitud."
            AppLanguage.GERMAN -> "Wähle, wie viele kuratierte Werkzeugnamen und Schemas das lokale Modell vor jeder Anfrage erhält."
            AppLanguage.PORTUGUESE -> "Escolha quantos nomes e formatos de ferramentas selecionados o modelo local recebe antes de cada solicitação."
            AppLanguage.FRENCH -> "Choisissez combien de noms et schémas d’outils sélectionnés le modèle local reçoit avant chaque requête."
            AppLanguage.ENGLISH -> "Choose how many curated tool names and argument shapes the local model receives before every request."
        }
        "tool_mode_small" -> when (language) {
            AppLanguage.CHINESE -> "小型模型"
            AppLanguage.SPANISH -> "Modelo pequeño"
            AppLanguage.GERMAN -> "Kleines Modell"
            AppLanguage.PORTUGUESE -> "Modelo pequeno"
            AppLanguage.FRENCH -> "Petit modèle"
            AppLanguage.ENGLISH -> "Small model"
        }
        "tool_mode_general" -> when (language) {
            AppLanguage.CHINESE -> "通用模型"
            AppLanguage.SPANISH -> "Modelo general"
            AppLanguage.GERMAN -> "Allgemeines Modell"
            AppLanguage.PORTUGUESE -> "Modelo geral"
            AppLanguage.FRENCH -> "Modèle général"
            AppLanguage.ENGLISH -> "General model"
        }
        "tool_mode_large" -> when (language) {
            AppLanguage.CHINESE -> "大型模型"
            AppLanguage.SPANISH -> "Modelo grande"
            AppLanguage.GERMAN -> "Großes Modell"
            AppLanguage.PORTUGUESE -> "Modelo grande"
            AppLanguage.FRENCH -> "Grand modèle"
            AppLanguage.ENGLISH -> "Large model"
        }
        "tool_mode_small_description" -> when (language) {
            AppLanguage.CHINESE -> "发送四个核心工具结构，并加入请求明确需要的专用工具。上下文最小。"
            AppLanguage.SPANISH -> "Envía cuatro esquemas básicos y añade herramientas especializadas inferidas de la solicitud. Contexto mínimo."
            AppLanguage.GERMAN -> "Sendet vier Kernschemas plus aus der Anfrage abgeleitete Spezialwerkzeuge. Kleinster Kontext."
            AppLanguage.PORTUGUESE -> "Envia quatro formatos principais e adiciona ferramentas especializadas inferidas do pedido. Contexto mínimo."
            AppLanguage.FRENCH -> "Envoie quatre schémas essentiels et les outils spécialisés déduits de la demande. Contexte minimal."
            AppLanguage.ENGLISH -> "Sends four core schemas plus specialized tools inferred from the request. Smallest context."
        }
        "tool_mode_general_description" -> when (language) {
            AppLanguage.CHINESE -> "推荐。始终发送常用文件、终端、Linux、Android、自动化、诊断和记忆工具的精简结构。"
            AppLanguage.SPANISH -> "Recomendado. Siempre envía esquemas compactos para archivos, terminal, Linux, Android, automatización, diagnóstico y memoria."
            AppLanguage.GERMAN -> "Empfohlen. Sendet immer kompakte Schemas für Dateien, Terminal, Linux, Android, Automatisierung, Diagnose und Speicher."
            AppLanguage.PORTUGUESE -> "Recomendado. Sempre envia formatos compactos para arquivos, terminal, Linux, Android, automação, diagnóstico e memória."
            AppLanguage.FRENCH -> "Recommandé. Envoie toujours des schémas compacts pour fichiers, terminal, Linux, Android, automatisation, diagnostic et mémoire."
            AppLanguage.ENGLISH -> "Recommended. Always sends compact file, terminal, Linux, Android, automation, diagnostics, and memory schemas."
        }
        "tool_mode_large_description" -> when (language) {
            AppLanguage.CHINESE -> "发送完整的紧凑工具目录。适合上下文较大的模型，但占用更多 token。"
            AppLanguage.SPANISH -> "Envía el catálogo compacto completo. Adecuado para modelos con más contexto, pero usa más tokens."
            AppLanguage.GERMAN -> "Sendet den vollständigen kompakten Werkzeugkatalog. Für größere Kontexte, benötigt aber mehr Tokens."
            AppLanguage.PORTUGUESE -> "Envia o catálogo compacto completo. Para modelos com contexto maior, mas usa mais tokens."
            AppLanguage.FRENCH -> "Envoie le catalogue compact complet. Pour les modèles à grand contexte, avec davantage de jetons."
            AppLanguage.ENGLISH -> "Sends the complete compact catalog. Best for larger-context models, but uses more tokens."
        }
        "api_knobs_title" -> when (language) {
            AppLanguage.CHINESE -> "对 API 模型使用生成参数"
            AppLanguage.SPANISH -> "Usar controles de generación para API"
            AppLanguage.GERMAN -> "Generierungsregler für API-Modelle"
            AppLanguage.PORTUGUESE -> "Usar controles de geração para APIs"
            AppLanguage.FRENCH -> "Utiliser les réglages de génération API"
            AppLanguage.ENGLISH -> "Use generation knobs for API models"
        }
        "api_knobs_description" -> when (language) {
            AppLanguage.CHINESE -> "关闭时，提供商模型会保持现有默认值。"
            AppLanguage.SPANISH -> "Desactivado mantiene los modelos del proveedor con sus valores predeterminados."
            AppLanguage.GERMAN -> "Aus lässt Anbieter-Modelle bei ihren vorhandenen Standardwerten."
            AppLanguage.PORTUGUESE -> "Desativado mantém os modelos do provedor nos padrões atuais."
            AppLanguage.FRENCH -> "Désactivé garde les modèles fournisseur sur leurs valeurs par défaut."
            AppLanguage.ENGLISH -> "Off keeps provider models on their existing defaults."
        }
        "max_tokens" -> when (language) {
            AppLanguage.CHINESE -> "最大 token 数"
            AppLanguage.SPANISH -> "Tokens máximos"
            AppLanguage.GERMAN -> "Max. Tokens"
            AppLanguage.PORTUGUESE -> "Tokens máximos"
            AppLanguage.FRENCH -> "Tokens max."
            AppLanguage.ENGLISH -> "Max tokens"
        }
        "accelerator" -> when (language) {
            AppLanguage.CHINESE -> "加速器"
            AppLanguage.SPANISH -> "Acelerador"
            AppLanguage.GERMAN -> "Beschleuniger"
            AppLanguage.PORTUGUESE -> "Acelerador"
            AppLanguage.FRENCH -> "Accélérateur"
            AppLanguage.ENGLISH -> "Accelerator"
        }
        "accelerator_description" -> when (language) {
            AppLanguage.CHINESE -> "自动会使用 Agent 运行时默认值。可选择经过实现的 CPU 或 GPU 路径；Agent 尚未实现独立 NPU 后端。"
            AppLanguage.SPANISH -> "Auto mantiene el valor predeterminado. Elige las rutas CPU o GPU implementadas; Agent aún no implementa un backend NPU independiente."
            AppLanguage.GERMAN -> "Auto nutzt den Runtime-Standard. Wähle die implementierten CPU- oder GPU-Pfade; Agent hat noch kein separates NPU-Backend."
            AppLanguage.PORTUGUESE -> "Auto mantém o padrão do runtime. Escolha as rotas CPU ou GPU implementadas; o Agent ainda não implementa um backend NPU separado."
            AppLanguage.FRENCH -> "Auto garde le réglage du runtime. Choisissez les chemins CPU ou GPU implémentés ; Agent n’a pas encore de backend NPU distinct."
            AppLanguage.ENGLISH -> "Auto keeps the runtime default. Choose the implemented CPU or GPU paths; Agent does not yet implement a separate NPU backend."
        }
        "system_prompt_placeholder" -> when (language) {
            AppLanguage.CHINESE -> "Agent 回复的可选指令。"
            AppLanguage.SPANISH -> "Instrucciones opcionales para las respuestas de Agent."
            AppLanguage.GERMAN -> "Optionale Anweisungen für Agent-Antworten."
            AppLanguage.PORTUGUESE -> "Instruções opcionais para respostas do Agent."
            AppLanguage.FRENCH -> "Instructions facultatives pour les réponses de Agent."
            AppLanguage.ENGLISH -> "Optional instructions for Agent replies."
        }
        "clear_prompt" -> when (language) {
            AppLanguage.CHINESE -> "清空提示词"
            AppLanguage.SPANISH -> "Borrar prompt"
            AppLanguage.GERMAN -> "Prompt löschen"
            AppLanguage.PORTUGUESE -> "Limpar prompt"
            AppLanguage.FRENCH -> "Effacer le prompt"
            AppLanguage.ENGLISH -> "Clear prompt"
        }
        "save_model_configuration" -> when (language) {
            AppLanguage.CHINESE -> "保存模型配置"
            AppLanguage.SPANISH -> "Guardar configuración del modelo"
            AppLanguage.GERMAN -> "Modellkonfiguration speichern"
            AppLanguage.PORTUGUESE -> "Salvar configuração do modelo"
            AppLanguage.FRENCH -> "Enregistrer la configuration modèle"
            AppLanguage.ENGLISH -> "Save model configuration"
        }
        "default" -> when (language) {
            AppLanguage.CHINESE -> "默认"
            AppLanguage.SPANISH -> "Predeterminado"
            AppLanguage.GERMAN -> "Standard"
            AppLanguage.PORTUGUESE -> "Padrão"
            AppLanguage.FRENCH -> "Par défaut"
            AppLanguage.ENGLISH -> "Default"
        }
        "auto" -> when (language) {
            AppLanguage.CHINESE -> "自动"
            AppLanguage.SPANISH -> "Auto"
            AppLanguage.GERMAN -> "Auto"
            AppLanguage.PORTUGUESE -> "Auto"
            AppLanguage.FRENCH -> "Auto"
            AppLanguage.ENGLISH -> "Auto"
        }
        else -> key
    }
}
