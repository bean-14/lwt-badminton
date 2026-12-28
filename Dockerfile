FROM node:20-alpine as build-stage

WORKDIR /app
RUN corepack enable
# 固定 pnpm 10（与 web-ci 使用的 pnpm 10 / 本地验证版本一致）。
# 不要用 pnpm@latest：pnpm 12 默认拦截依赖的构建脚本，会让 esbuild 等安装失败。
RUN corepack prepare pnpm@10.18.1 --activate

RUN npm config set registry https://registry.npmmirror.com

COPY .npmrc package.json pnpm-lock.yaml ./
# HUSKY=0：构建镜像里没有 .git，跳过 husky 的 git hook 安装
RUN HUSKY=0 pnpm install --frozen-lockfile

COPY . .
RUN pnpm build

FROM nginx:stable-alpine as production-stage

COPY --from=build-stage /app/dist /usr/share/nginx/html
EXPOSE 80

CMD ["nginx", "-g", "daemon off;"]