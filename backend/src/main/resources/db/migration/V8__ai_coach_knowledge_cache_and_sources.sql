-- Only embeddings of bundled knowledge documents are cached, never member prompts.
CREATE TABLE ai_knowledge_embeddings (
    content_hash BINARY(32) NOT NULL CONSTRAINT pk_ai_knowledge_embeddings PRIMARY KEY,
    vector_data VARBINARY(MAX) NOT NULL
);

ALTER TABLE chat_messages ADD sources NVARCHAR(MAX) NULL;
