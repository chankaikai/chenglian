# 80 与 443 两个站点共用的配置
root /usr/share/nginx/html;
index index.html;
client_max_body_size 120m;

location /api/ {
  proxy_pass http://backend:8080;
  proxy_set_header Host $host;
  proxy_set_header X-Real-IP $remote_addr;
  proxy_set_header X-Forwarded-For $remote_addr;
  proxy_read_timeout 60s;
}

# 会议录制上传：文件可能很大，直接流式转发
location ~ ^/api/meetings/\d+/recordings$ {
  client_max_body_size 2g;
  proxy_request_buffering off;
  proxy_pass http://backend:8080;
  proxy_set_header Host $host;
  proxy_set_header X-Real-IP $remote_addr;
  proxy_set_header X-Forwarded-For $remote_addr;
  proxy_read_timeout 1800s;
  proxy_send_timeout 1800s;
}

location /api/migration/ {
  client_max_body_size 2g;
  proxy_request_buffering off;
  proxy_buffering off;
  proxy_pass http://backend:8080;
  proxy_set_header Host $host;
  proxy_set_header X-Real-IP $remote_addr;
  proxy_set_header X-Forwarded-For $remote_addr;
  proxy_read_timeout 1800s;
  proxy_send_timeout 1800s;
}

# 在线会议信令（WebSocket）转发到 livekit 容器
location /livekit/ {
  proxy_pass http://livekit:7880/;
  proxy_http_version 1.1;
  proxy_set_header Upgrade $http_upgrade;
  proxy_set_header Connection "upgrade";
  proxy_set_header Host $host;
  proxy_read_timeout 3600s;
  proxy_send_timeout 3600s;
}

# 带哈希的静态资源：浏览器缓存一年，第二次打开几乎不用再下载
location /assets/ {
  expires 1y;
  add_header Cache-Control "public, immutable";
  try_files $uri =404;
}

# 入口页每次都校验，保证升级后能拿到新版本
location = /index.html {
  add_header Cache-Control "no-cache";
}

location / {
  try_files $uri $uri/ /index.html;
}
