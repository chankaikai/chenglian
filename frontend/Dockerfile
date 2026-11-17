FROM node:20-alpine AS build
WORKDIR /app
COPY package.json ./
RUN npm install --no-audit --no-fund --legacy-peer-deps
COPY . .
# Univer/tiptap 等依赖较大，默认 2GB 堆会内存溢出
RUN NODE_OPTIONS=--max-old-space-size=6144 npm run build

FROM nginx:1.27-alpine
RUN apk add --no-cache openssl
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY locations.inc /etc/nginx/scm-locations.inc
RUN echo 'include /etc/nginx/scm-locations.inc;' > /etc/nginx/scm-http.inc
COPY gen-cert.sh /docker-entrypoint.d/40-gen-cert.sh
RUN chmod +x /docker-entrypoint.d/40-gen-cert.sh && sed -i 's/\r$//' /docker-entrypoint.d/40-gen-cert.sh
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80 443
