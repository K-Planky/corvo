# Othello client (React + Vite)

The client displays the board, legal moves and clocks supplied by the server.
It submits moves over HTTP and receives opponent moves and match notifications over WebSocket.

## Develop

Follow the [backend setup](../README.md#getting-started) first. With Node.js 20 or newer,
run these commands from the frontend directory.

```bash
npm install
npm run dev
```

Open http://localhost:5173. Vite proxies `/health`, `/api` and `/ws` to Spring on port 8080.

## Test and build

```bash
npm test
npm run build
```

The build type-checks the client and writes the bundle to `dist/`. The Docker build includes
that bundle in the Spring jar so the client and API share an origin.
