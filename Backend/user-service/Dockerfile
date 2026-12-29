FROM node:20-alpine
WORKDIR /app
COPY package.json .
RUN npm install --omit=dev
COPY index.js keycloak.js metrics.js openapi.json password.js ./
EXPOSE 8087
CMD ["node","index.js"]
