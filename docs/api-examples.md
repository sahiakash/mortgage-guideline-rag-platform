# API Examples

## Health

```bash
curl http://127.0.0.1:8088/actuator/health
curl http://127.0.0.1:8101/health
```

## Retrieval Only

```bash
curl --location 'http://127.0.0.1:8088/api/rag/retrieve' \
  --header 'Content-Type: application/json' \
  --data '{
    "query": "IRS Form 4506-C age limit",
    "agency": "Fannie_Mae",
    "sectionId": null,
    "topK": 5,
    "currentOnly": true
  }'
```

Expected behavior: returns retrieved chunks and should include section `B3-2-02` when the Selling Guide is ingested with compatible embeddings.

## Grounded Guideline Answer

```bash
curl --max-time 300 --location 'http://127.0.0.1:8088/api/rag/query' \
  --header 'Content-Type: application/json' \
  --data '{
    "query": "How long is IRS Form 4506-C valid after the borrower signs it?",
    "agency": "Fannie_Mae",
    "sectionId": null,
    "topK": 5,
    "currentOnly": true
  }'
```

Expected behavior: returns a cited answer that IRS Form 4506-C is valid for 120 days after completion/signature when retrieved evidence supports it.

## DU XML Document Checklist

```bash
curl --max-time 300 --location 'http://127.0.0.1:8088/api/rag/document-checklist' \
  --form 'file=@"XML/DI-C01_DU Spec 1.9.1_Fixed Primary Attchd.xml"' \
  --form 'agency="Fannie_Mae"' \
  --form 'currentOnly="true"' \
  --form 'topK="3"' \
  --form 'includeEvidence="true"'
```

Expected behavior: returns a loan summary, cited checklist items, warnings, model metadata, and an `auditId`.

## Audit Inspection

```bash
PGPASSWORD=postgres psql -h 127.0.0.1 -p 5432 -U postgres -d postgres \
  -c "SELECT id, user_query, extracted_metadata, retrieved_child_ids, response FROM mortgage_rag_audit_log ORDER BY id DESC LIMIT 3;"
```

