import "@fontsource/instrument-sans/400.css";
import "@fontsource/instrument-sans/600.css";
import "@fontsource/ibm-plex-mono/400.css";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";

import { App } from "./app/App";
import { createTraceApi } from "./shared/api/trace-api";
import "./styles.css";

createRoot(document.getElementById("root")!).render(<StrictMode><App api={createTraceApi()} /></StrictMode>);
