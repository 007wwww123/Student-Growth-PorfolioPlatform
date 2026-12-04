# 精简运行镜像：只拷贝本地构建好的 dist，不在服务器上跑 npm
# 构建上下文 = /opt/growth/frontend，需包含 dist/ 与 nginx.conf
FROM nginx:1.27-alpine

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY dist /usr/share/nginx/html

EXPOSE 80
