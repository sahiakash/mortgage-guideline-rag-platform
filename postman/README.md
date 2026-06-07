# Postman Collection

Import the collection from the project root:

```text
RAG POC API Collection.postman_collection.json
```

The collection includes:

- Health check
- Retrieval-only search
- Grounded RAG answer query
- DU XML document checklist upload

Set `baseUrl` to:

```text
http://localhost:8088
```

For the DU XML checklist request, select the DU XML file in the multipart `file` field and pass `agency=Fannie_Mae`.

