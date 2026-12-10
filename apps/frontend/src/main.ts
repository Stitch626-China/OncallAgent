import { createApp } from "vue";
import { createPinia } from "pinia";

import App from "./App.vue";
import { APP_TITLE } from "./config";
import { createAppRouter } from "./router";
import { createAuthRouteAccess, useAuthStore } from "./stores/auth";
import "./styles.css";

document.title = APP_TITLE;
const app = createApp(App);
const pinia = createPinia();
app.use(pinia);
app.use(createAppRouter(createAuthRouteAccess(useAuthStore(pinia))));
app.mount("#app");
