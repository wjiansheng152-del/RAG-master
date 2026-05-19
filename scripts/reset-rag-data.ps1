# 清空 RAG 演示数据：MySQL 文档/会话、PostgreSQL chunk、RabbitMQ 入库队列、MinIO 卷
# 用法（在项目根目录）： .\scripts\reset-rag-data.ps1
# 注意：会删除所有已上传文档与对话记录，不可恢复。

$ErrorActionPreference = "Stop"
Set-Location (Split-Path $PSScriptRoot -Parent)

Write-Host "停止 rag-app、minio ..."
docker compose stop rag-app minio | Out-Null

Write-Host "清空 MySQL（document、chat_*）..."
docker exec rag-assistant-mysql mysql -urag -prag rag -e @"
SET FOREIGN_KEY_CHECKS=0;
TRUNCATE TABLE chat_message;
TRUNCATE TABLE chat_session_document;
TRUNCATE TABLE chat_session;
TRUNCATE TABLE document;
SET FOREIGN_KEY_CHECKS=1;
"@

Write-Host "清空 PostgreSQL rag_chunk ..."
docker exec rag-assistant-postgres psql -U rag -d rag -c "DELETE FROM rag_chunk;"

Write-Host "清空 RabbitMQ 队列 ingest.document.q ..."
docker exec rag-assistant-rabbitmq rabbitmqctl purge_queue ingest.document.q 2>$null

Write-Host "删除 MinIO 数据卷 rag-assistant_minio_data ..."
docker rm rag-assistant-minio 2>$null
docker volume rm rag-assistant_minio_data 2>$null

Write-Host "启动 minio、rag-app ..."
docker compose up -d minio rag-app

Write-Host "完成。请重新上传文档后再新建对话。"
