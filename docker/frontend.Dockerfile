FROM node:22-bookworm-slim AS frontend-build
WORKDIR /build
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/index.html frontend/vite.config.js ./
COPY frontend/public/ public/
COPY frontend/src/ src/
ARG VITE_PRIVACY_CONTROLLER
ARG VITE_PRIVACY_CONTACT_EMAIL
RUN npm run build

FROM nginx:stable-alpine AS frontend
ENV PORT=80 \
    PLANTPLAN_BACKEND_ORIGIN=http://backend:8080 \
    PLANTPLAN_CLIENT_IP_SOURCE=direct \
    NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1 \
    NGINX_ENVSUBST_FILTER="^(PORT|PLANTPLAN_BACKEND_ORIGIN|PLANTPLAN_CLIENT_IP_SOURCE|NGINX_LOCAL_RESOLVERS)$"
COPY docker/nginx.conf /etc/nginx/templates/default.conf.template
COPY --from=frontend-build /build/dist/ /usr/share/nginx/html/
