# 使用官方轻量级 Python 镜像
FROM python:3.9-slim

WORKDIR /app

# 复制依赖清单并安装
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# 复制源代码
COPY app.py .

# 暴露 5000 端口
EXPOSE 5000

# 启动命令
CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "5000"]