FROM node:22-alpine AS build
WORKDIR /src
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM nginx:1.27-alpine
COPY --from=build /src/dist/ /usr/share/nginx/html/
COPY infra/nginx/default.conf /etc/nginx/conf.d/default.conf
RUN sed -i -E 's@^[[:space:]]*pid[[:space:]]+[^;]+;@pid /tmp/nginx.pid;@; /^[[:space:]]*user[[:space:]]+/d' /etc/nginx/nginx.conf \
    && grep -q '^pid /tmp/nginx.pid;' /etc/nginx/nginx.conf \
    && chown -R nginx:nginx /var/cache/nginx
USER nginx
ENTRYPOINT ["nginx", "-g", "daemon off;"]
