-- Local multilingual embedding model for the nail knowledge base.
-- Requires Ollama on http://127.0.0.1:11434 with: ollama pull bge-m3
INSERT INTO chat_model (
    id, category, model_name, provider_code, model_describe, model_dimension,
    model_show, api_host, api_key, create_dept, create_by, create_time,
    update_by, update_time, remark, tenant_id
)
SELECT
    2095000000000000001, 'vector', 'bge-m3', 'ollama',
    'Local multilingual embedding model for nail RAG', 1024,
    'N', 'http://127.0.0.1:11434', '', 103, 1, NOW(),
    1, NOW(), 'Local Ollama model; no external API key required', 0
WHERE NOT EXISTS (
    SELECT 1 FROM chat_model WHERE model_name = 'bge-m3'
);
