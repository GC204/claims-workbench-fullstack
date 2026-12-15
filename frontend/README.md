# ProtectYou Claims Workbench

Requires Node.js 22.22.3 or newer.

```sh
npm install
npm start
npm test -- --watch=false
npm run build
npm run gen:api
```

`npm start` serves the Angular app at `http://localhost:4200` and proxies `/api` requests to the backend on port `8080`. `npm run gen:api` regenerates the typed client from `../api/openapi.yaml`.
