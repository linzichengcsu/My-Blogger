# Ubuntu Server 虚拟机部署手册（VMware）

> 适用项目：My-Personal-Blogger（行吟博客）
>
> 本文只做**虚拟机与操作系统层面的部署**：在 VMware 里装好一台 Ubuntu Server，配好网络、SSH、Docker 与内核参数，让它具备承载本项目的能力。
>
> **应用本身的部署不在这里**，装完虚拟机后请接续 [docker-redis-elasticsearch-deployment.md](docker-redis-elasticsearch-deployment.md)。
>
> 本文档仅提供步骤说明，不代替你执行部署。

| 项目 | 本次取值 | 说明 |
|---|---|---|
| 镜像 | `ubuntu-26.04.1-live-server-amd64 (1).iso` | 位于 `D:\大三上课程\虚拟机\`，约 2.79 GiB |
| 宿主机 | Windows + VMware（Workstation 17.x 及以上） | 通过 VMware 图形界面操作 |
| 客户机 | Ubuntu Server 26.04 LTS（amd64） | 无桌面，纯命令行（TUI 安装器） |
| 虚拟网络 | 默认 NAT（VMnet8） | 需要局域网其他设备访问时改桥接，见第五节 |
| 部署目标 | 本项目的 7 个容器：MySQL 9.7 / Redis 7.4 / Elasticsearch 9.4.5 / MinIO / MailHog / 后端 / 前端 Nginx | 见 `deploy/docker-compose.yml` |

---

## 一、开始前的三个事实

1. **镜像文件名带空格和括号**（`...amd64 (1).iso`），这是浏览器重复下载产生的副本。VMware 能正常识别，**不需要重命名**；若你坚持重命名，必须保留 `.iso` 后缀。以文件大小 2.79 GiB 为准，不要选到 0 字节或未下载完的文件。
2. **这台虚拟机是要跑 7 个容器**（数据库 + 缓存 + 搜索引擎 + 对象存储 + Java 应用），不是"能开机就行"。按第二节的推荐配置给资源，低于最小配置在 Elasticsearch 启动阶段就会失败。
3. **宿主机与虚拟机共用同一块物理 CPU 和内存**。给虚拟机 8 GB 内存的前提是宿主机至少有 16 GB；宿主机只有 8 GB 时请按最小配置来，并关闭宿主机的其他大内存程序。

---

## 二、资源规划

| 资源 | 最小可用 | 推荐 | 依据 |
|---|---|---|---|
| CPU 核数 | 2 | 4 | 后端 JVM + ES + MySQL 并发启动；不建议超过宿主机物理核数的一半 |
| 内存 | 4 GB | 8 GB | ES 堆 512 MB、后端容器上限 2 GB、MySQL 默认缓冲池约 1 GB，其余留给系统 |
| 虚拟磁盘 | 40 GB | 80 GB | 系统约 8 GB + 镜像约 4 GB（含 ES/MySQL 基础镜像）+ MySQL/ES 数据卷增长 + 构建缓存 |
| 磁盘类型 | SCSI（默认即可） | NVMe | 选默认值，不要手工改成 IDE |
| 网络适配器 | NAT | NAT（对外演示时桥接） | NAT 下宿主机可直接访问，无需占用局域网 IP |
| 显存 / 3D 加速 | 关闭 3D 加速 | 关闭 3D 加速 | 服务器不需要图形加速，开启反而可能引起控制台黑屏 |

> 虚拟磁盘建议选"将虚拟磁盘存储为单个文件"，避免目录里出现大量 `s001.vmdk` 分片；但单个文件在移动/复制时要整体拷贝。

---

## 三、校验镜像（可选，建议做）

Windows PowerShell（无需管理员）：

```powershell
Get-FileHash -Algorithm SHA256 'D:\大三上课程\虚拟机\ubuntu-26.04.1-live-server-amd64 (1).iso'
```

把输出与官方 `SHA256SUMS` 中 `...-live-server-amd64.iso` 那一行对比。哈希不一致说明下载损坏，重下比在安装中途报错再排查划算得多。

---

## 四、在 VMware 中新建虚拟机

1. 打开 VMware，**文件 → 新建虚拟机**，选择"**自定义（高级）**"。
2. 硬件兼容性：保持默认（当前 VMware 版本）。
3. 安装来源：选"**安装程序光盘映像文件（iso）**"，浏览到 `D:\大三上课程\虚拟机\ubuntu-26.04.1-live-server-amd64 (1).iso`。
   - VMware 可能提示"无法检测此操作系统"，忽略即可，下一步手动指定。
4. 客户机操作系统：**Linux** → 版本选 **Ubuntu 64 位**。
5. 虚拟机名称与位置：名称建议 `blog-ubuntu-server`；位置**不要放在 `D:\大三上课程\虚拟机\` 里和 iso 混在一起**，建议 `D:\VMs\blog-ubuntu-server\`（该目录会增长到几十 GB，提前确认 D 盘剩余空间）。
6. 处理器：数量 1，每个处理器内核数 **2**（推荐配置改成 1×4）。
7. 内存：**8192 MB**（最小配置给 4096 MB）。
8. 网络类型：**NAT**。
9. I/O 控制器类型：默认（LSI Logic 或 NVMe 均可）。
10. 虚拟磁盘类型：默认（SCSI / NVMe）。
11. 磁盘：**创建新虚拟磁盘**，大小 **80 GB**，**不勾选**"立即分配所有磁盘空间"，选"将虚拟磁盘存储为单个文件"。
12. 完成前点"**自定义硬件**"，确认：
    - 显示器 → **取消勾选"加速 3D 图形"**；
    - CD/DVD 已指向上述 iso，并勾选"启动时连接"；
    - 不需要打印机、声卡，可移除。
13. 点"完成"，虚拟机自动开机进入安装器。

---

## 五、Ubuntu Server 安装（TUI 逐屏）

安装器是文本界面：方向键移动、`Tab` 切换按钮、`空格` 勾选、`Enter` 确认。

| # | 屏幕 | 操作 |
|---|---|---|
| 1 | Language | 选 `English`（保持英文，后续搜报错信息更容易命中资料；中文界面在 TTY 下常有乱码） |
| 2 | Installer update available | 选 `Continue without updating`（避免安装阶段依赖外网） |
| 3 | Keyboard | `English (US)`，按 `Done` |
| 4 | Type of install | 选 **Ubuntu Server**（不要选 minimized，minimized 会裁掉部分调试与文档工具） |
| 5 | Network configuration | 先保持 DHCP，记下自动获得的地址，按 `Done`（静态 IP 装完后在系统内配，见第六节） |
| 6 | Proxy | 留空 |
| 7 | Ubuntu archive mirror | 默认即可（装完系统后再换国内源，见第八节） |
| 8 | Guided storage configuration | 选 **Use an entire disk**，勾选 **Set up this disk as an LVM group**，`Done`。确认分区方案页直接 `Done` |
| 9 | Storage summary | **核对"要格式化的磁盘"是本虚拟机的 80 GB 磁盘**，不要选到别的主机磁盘 |
| 10 | Profile | 依次填 `Your name`、`Your server's name`（建议 `blog-server`）、`Username`（后续命令以 `hw` 为例）、`Password`。**密码和用户名务必记下来** |
| 11 | Ubuntu Pro | 选 `Skip for now` |
| 12 | SSH Setup | **勾选 `Install OpenSSH server`**，`Import SSH identity` 选 `No`（首次部署用密码登录，后续再换密钥） |
| 13 | Featured Server Snaps | 全部不勾选（Docker 用 apt 装，不用 snap），`Done` |
| 14 | Installing | 等待，过程中会自动下载部分包；若长时间卡在 `curtin` 阶段多为网络问题，见第十一节 |
| 15 | Reboot Now | 提示 `Reboot Now` 时按回车；若提示 "Please remove the installation medium"，直接回车，VMware 会自动从硬盘引导 |

重启后出现 `blog-server login:` 即为安装成功。用第 10 步的账号密码登录。

---

## 六、首次登录后的基础检查

```bash
# 1. 系统版本与内核
lsb_release -a
uname -r

# 2. 网卡与地址（记下网卡名，通常是 ens33 / ens160）
ip -brief address

# 3. 磁盘（根分区应为 70 GB 左右；若只有十几 GB 说明 LVM 未占满整盘，见第十一节）
df -h /

# 4. 内存
free -h

# 5. 时区（默认 UTC，改上海并开 NTP）
sudo timedatectl set-timezone Asia/Shanghai
sudo timedatectl set-ntp true
timedatectl

# 6. SSH 服务状态
systemctl status ssh --no-pager
```

---

## 七、固定 IP、SSH 与从主机连接

### 7.1 确定用哪种网络

| 场景 | 选 NAT | 选桥接 |
|---|---|---|
| 只在宿主机上访问博客 | ✅ | 也支持 |
| 手机/其他电脑访问演示 | 需要额外做端口映射 | ✅ 推荐 |
| 不想占用局域网 IP、换环境即用 | ✅ | ❌ |

### 7.2 NAT 下的静态 IP

先在 VMware 菜单 **编辑 → 虚拟网络编辑器**（需管理员）→ 选中 `VMnet8` → "NAT 设置"与"DHCP 设置"，确认**子网网段**和**网关地址**（NAT 网关通常为该网段 `.2`，例如 `192.168.164.2`）。子网网段也可直接在"VMnet8"页面看到。

停用 cloud-init 对网络配置的接管（否则重启后 netplan 改动会被覆盖）：

```bash
sudo tee /etc/cloud/cloud.cfg.d/99-disable-network-config.cfg >/dev/null <<'EOF'
network: {config: disabled}
EOF
```

编辑 `/etc/netplan/50-cloud-init.yaml`（以网卡 `ens33`、NAT 网段 `192.168.164.0/24` 为例，请替换成上一步确认的值）：

```yaml
network:
  version: 2
  ethernets:
    ens33:
      dhcp4: false
      addresses:
        - 192.168.164.128/24
      routes:
        - to: default
          via: 192.168.164.2
      nameservers:
        addresses: [223.5.5.5, 119.29.29.29]
      dhcp6: false
      accept-ra: false
```

应用并验证（`netplan try` 会在 120 秒内不确认就自动回滚，避免把自己锁在外面）：

```bash
sudo chmod 600 /etc/netplan/50-cloud-init.yaml
sudo netplan generate
sudo netplan try      # 确认能 ping 通网关后按 Enter 保留
ping -c 3 192.168.164.2
ping -c 3 223.5.5.5
```

> NAT 网段里不要用 `.1`、`.2`、`.254`（宿主/网关/广播占用），`.128` 以上一般安全。

### 7.3 桥接下保持 DHCP（最简单）

安装器已经配好 DHCP，无需改 netplan。若桥接后拿不到地址，检查 **虚拟网络编辑器** 里 `VMnet0` 桥接的物理网卡是否选对（有线/无线要区分），并确认公司或校园网是否限制 MAC 地址。

### 7.4 从 Windows 连接

```powershell
# 在虚拟机控制台里执行 ip -brief address 得到地址，然后从宿主机：
ssh hw@192.168.164.128
```

首次连接会提示指纹，输入 `yes`；密码输入时不回显属正常。

想把文件拖拽/复制粘贴打通，装完 open-vm-tools 后重启即可（见第九节）。

---

## 八、换成国内镜像源并更新系统

Ubuntu 26.04 使用 DEB822 格式的源文件 `/etc/apt/sources.list.d/ubuntu.sources`。**不要按老教程改 `/etc/apt/sources.list`**（新版本该文件可能不存在或为空）。

先备份，再整文件替换为清华源，版本代号用系统自带变量取，避免写错：

```bash
sudo cp /etc/apt/sources.list.d/ubuntu.sources /etc/apt/sources.list.d/ubuntu.sources.bak

. /etc/os-release
sudo tee /etc/apt/sources.list.d/ubuntu.sources >/dev/null <<EOF
Types: deb
URIs: https://mirrors.tuna.tsinghua.edu.cn/ubuntu/
Suites: ${VERSION_CODENAME} ${VERSION_CODENAME}-updates ${VERSION_CODENAME}-backports
Components: main restricted universe multiverse
Signed-By: /usr/share/keyrings/ubuntu-archive-keyring.gpg

Types: deb
URIs: https://mirrors.tuna.tsinghua.edu.cn/ubuntu/
Suites: ${VERSION_CODENAME}-security
Components: main restricted universe multiverse
Signed-By: /usr/share/keyrings/ubuntu-archive-keyring.gpg
EOF

sudo apt update
sudo apt -y upgrade
sudo apt -y install curl git ca-certificates vim htop net-tools
sudo reboot
```

若 `apt update` 报镜像里没有该代号（新版本 LTS 刚发布时镜像同步会延迟），把 `mirrors.tuna.tsinghua.edu.cn` 换成 `mirrors.aliyun.com` 再试；都不可用时先恢复备份文件用官方源。

---

## 九、安装 open-vm-tools（主机与虚拟机协作）

```bash
sudo apt -y install open-vm-tools
sudo reboot
```

装完后：宿主机可复制文本到虚拟机控制台，虚拟机内关机/重启也更平滑。**共享文件夹**对 Linux 客户机不再推荐，传文件统一走 `scp`（见第十节）。

---

## 十、安装 Docker Engine + Compose v2

本项目 `deploy/docker-compose.yml` 使用 compose v2（`name:` 顶层字段、`deploy.resources`），**必须是 `docker compose`（v2 子命令），不能用老式 `docker-compose`（v1）**。

### 10.1 官方仓库安装（推荐）

```bash
sudo install -m 0755 -d /etc/apt/keyrings

# GPG 公钥（国内用阿里云镜像，官方源为 https://download.docker.com/linux/ubuntu/gpg）
curl -fsSL https://mirrors.aliyun.com/docker-ce/linux/ubuntu/gpg \
  | sudo gpg --dearmor -o /etc/apt/keyrings/docker.gpg
sudo chmod a+r /etc/apt/keyrings/docker.gpg

# 源
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://mirrors.aliyun.com/docker-ce/linux/ubuntu $(. /etc/os-release && echo $VERSION_CODENAME) stable" \
  | sudo tee /etc/apt/sources.list.d/docker.list >/dev/null

sudo apt update
sudo apt -y install docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
```

若阿里云镜像尚无 26.04 对应目录（404），把两处 `mirrors.aliyun.com/docker-ce` 换成 `download.docker.com` 再执行；仍不行则用 10.2 的备选方案。

### 10.2 备选：Ubuntu 自带仓库

```bash
sudo apt -y install docker.io docker-compose-v2
```

版本略旧但可用；若 `docker compose version` 输出低于 v2.20，建议仍走 10.1。

### 10.3 免 sudo 与验证

```bash
sudo usermod -aG docker $USER
newgrp docker     # 或退出重新登录

docker version
docker compose version
docker run --rm hello-world
```

### 10.4（可选）配置镜像加速

`/etc/docker/daemon.json`：

```json
{
  "registry-mirrors": ["https://<你的加速地址>.mirror.aliyuncs.com"],
  "log-driver": "json-file",
  "log-opts": { "max-size": "50m", "max-file": "3" }
}
```

```bash
sudo systemctl daemon-reload && sudo systemctl restart docker
```

公共加速站经常失效，配置前先确认地址可用；**拉取失败时也可在宿主机 build 好镜像再导入**（`docker save` / `docker load` 或本机构建产物拷入），这与项目既有部署经验一致。

---

## 十一、为本项目做系统调优

以下三项直接对应 `deploy/docker-compose.yml` 的需求，缺一项就会出现容器反复重启。

### 11.1 Elasticsearch 必需的内核参数

ES 9.4.5 要求 `vm.max_map_count ≥ 262144`，否则容器启动后日志报 `max virtual memory areas vm.max_map_count [65530] is too low` 并退出：

```bash
echo 'vm.max_map_count=262144' | sudo tee /etc/sysctl.d/99-elasticsearch.conf
sudo sysctl --system
sysctl vm.max_map_count     # 应输出 262144
```

### 11.2 文件句柄上限

```bash
sudo tee /etc/security/limits.d/99-blog.conf >/dev/null <<'EOF'
*  soft  nofile  65536
*  hard  nofile  65536
EOF
```

重新登录后 `ulimit -n` 应为 65536。

### 11.3 交换空间与内存策略

- 虚拟磁盘 80 GB 时默认已有 4 GB 左右的 swap，`free -h` 确认即可，无需手工扩容。
- 不要为了"内存够用"禁用 swap：后端容器限制 2 GB、ES 堆 512 MB，同时启动的峰值靠 swap 兜底比 OOM 杀进程更好。
- 若宿主机内存紧张，可把虚拟机内存降到 4 GB，但**不要动 compose 里的内存上限**，否则容器会因限额大于可用内存而启动失败。

### 11.4 确认磁盘已用满整盘

```bash
df -h /
sudo vgs && sudo lvs
```

若根分区容量明显小于 80 GB（常见于手工分区），用 LVM 扩展：

```bash
sudo lvextend -l +100%FREE /dev/ubuntu-vg/ubuntu-lv
sudo resize2fs /dev/ubuntu-vg/ubuntu-lv
```

---

## 十二、创建快照（强烈建议）

在装 Docker **之前**和**之后**各做一次关机快照，出问题可秒级回退：

1. 虚拟机内 `sudo poweroff`；
2. VMware 菜单 **虚拟机 → 快照 → 拍摄快照**；
3. 名称规范：`00-clean-os`（系统装完）、`01-docker-ready`（第十一节完成）、`02-before-deploy`（首次启动 compose 前）；
4. 备注里写清对应用户名/静态 IP，便于日后辨认。

注意：快照**不是备份**，会持续占用虚拟机所在磁盘；数据卷一旦写入大量数据，快照文件会迅速变大。宿主机空间紧张时及时"管理快照 → 删除"。

---

## 十三、把项目源码送上虚拟机

在宿主机 PowerShell 里打包（排除构建产物与依赖，体积从数 GB 降到几十 MB）：

```powershell
tar -czf "$env:TEMP\blog-src.tar.gz" `
  --exclude=target --exclude=frontend/node_modules --exclude=frontend/dist `
  --exclude=.git --exclude=logs --exclude=uploads `
  -C "C:\Users\hw\Desktop\My-Blogger\My-Blogger" My-Blogger

scp "$env:TEMP\blog-src.tar.gz" hw@192.168.164.128:~/
```

虚拟机内解压：

```bash
mkdir -p ~/apps && tar -xzf ~/blog-src.tar.gz -C ~/apps
ls ~/apps/My-Blogger
```

也可以直接在虚拟机里 `git clone` 仓库，前提是仓库已推送且虚拟机可访问外网。

---

## 十四、部署完成后的验收清单

本手册只负责到"环境就绪"，以下检查用于确认虚拟机本身没问题；应用层的验收标准见 [docker-redis-elasticsearch-deployment.md](docker-redis-elasticsearch-deployment.md)。

| 检查项 | 命令 | 期望结果 |
|---|---|---|
| 系统版本 | `lsb_release -ds` | Ubuntu 26.04 LTS |
| 时区 | `timedatectl` | `Asia/Shanghai`，NTP 为 active |
| 静态 IP | `ip -brief address` | 固定地址，重启不变 |
| 外网 | `ping -c 3 223.5.5.5` | 通 |
| DNS | `getent hosts mirrors.tuna.tsinghua.edu.cn` | 返回地址 |
| SSH | 宿主机 `ssh hw@<ip>` | 免控制台登录成功 |
| Docker | `docker run --rm hello-world` | 打印 Hello from Docker |
| Compose | `docker compose version` | v2.20 及以上 |
| ES 内核参数 | `sysctl vm.max_map_count` | 262144 |
| 磁盘余量 | `df -h /` | 剩余 ≥ 30 GB |
| 快照 | VMware 快照管理器 | 至少存在 `01-docker-ready` |

---

## 十五、常见故障排查

| 现象 | 可能原因 | 处理 |
|---|---|---|
| 安装器卡在 `curtin` / 网络配置阶段 | 安装器在下载包但无法出网 | 检查 VMware NAT 服务（Windows 服务 `VMware NAT Service`）是否运行；改桥接重装 |
| 装完重启进入 `grub>` 或找不到系统 | 引导顺序/磁盘选择错误 | 检查 BIOS 中启动项，确认第 9 步格式化的确实是本虚拟机磁盘 |
| 虚拟机内 `ping` 不通、`ip a` 只有 `lo` | netplan 配置语法或网卡名写错 | `sudo netplan generate` 看报错；`ip link` 查真实网卡名 |
| 改完静态 IP 后失联 | 地址不在 NAT 子网内或网段冲突 | 用 VMware 控制台把 netplan 改回 DHCP；确认子网与 VMnet8 一致 |
| 宿主机 SSH `Connection refused` | 未装 OpenSSH server | 虚拟机内 `sudo apt install openssh-server`；或重装系统并在第 12 步勾选 |
| SSH 超时（不是 refused） | 网段不通 / 宿主机防火墙 | 先在虚拟机内 ping 宿主机；检查 Windows 防火墙对 VMnet8 的限制 |
| `apt update` 报 `404` / `Release file ... not found` | 镜像站未同步新版本代号 | 换阿里云源，或暂时用官方源 |
| Docker 拉镜像超时 | 网络受限 | 配镜像加速、重试；或宿主机 build 后 `docker save`/`docker load` 导入 |
| ES 容器反复重启 | `vm.max_map_count` 太小 | 按 11.1 设置并 `sudo sysctl --system` |
| 后端容器 OOM 退出 | 虚拟机内存小于 compose 限制 | 内存升到 8 GB，或下调 compose 中 `blog` 的 `limits.memory` |
| 控制台花屏/黑屏但 SSH 正常 | 3D 加速 | 关机后在"显示器"设置里关闭 3D 加速 |
| 系统时间偏差大 | NTP 不通 | `sudo timedatectl set-ntp false` 后手动 `sudo date -s`；或修 DNS |
| 虚拟机整体卡顿 | 分配核数超过物理核数、宿主机内存不足 | 降到 2 核 / 4 GB；关闭宿主机其他占用 |
| 磁盘写满 | 镜像与数据卷堆积 | `docker system df` → `docker image prune` / `docker builder prune` |

---

## 十六、恢复与重建路径

- **应用/容器搞坏了**：`cd ~/apps/My-Blogger/deploy && docker compose down`，回到快照 `01-docker-ready` 最干净。
- **系统搞坏了**：VMware 恢复 `00-clean-os`，按第八至十一节重跑一遍（约十几条命令）。
- **整机不要了**：VMware 中"从磁盘删除"，同时在宿主机删除 `D:\VMs\blog-ubuntu-server\` 目录；iso 可保留供下次安装。
- **想搬到别的机器**：关机后拷贝整个虚拟机目录（或做"导出为 OVF"），同版本 VMware 打开即可，注意重新确认静态 IP 与新环境网段是否冲突。

---

## 十七、公网 HTTPS 域名化部署（Cloudflare Tunnel）

本节记录本项目实际落地的路径：**VMware NAT 后的虚拟机 + 无公网 IP + Cloudflare Tunnel + 阿里云 `.top` 域名**，最终地址为 `https://blog.bardblog.top`。文中 `192.168.116.0/24`、`blog.bardblog.top` 均为本次实测值，换环境时按实际替换。

### 17.1 先判断入口条件，不要直接开端口

```bash
# 出口公网 IP（注意：这不等于你有入站能力）
curl -s https://ifconfig.me; echo

# 对比路由器/网关 WAN 口地址：不一致说明在 CGNAT 后，端口映射与 DDNS 全部无效
```

三种入口方案：

| 方案 | 需要公网 IP | 需要开入站端口 | ICP 备案 | 适用 |
|---|---|---|---|---|
| **Cloudflare Tunnel**（本次采用） | 不需要 | 不需要（纯出站） | 不需要 | 校园网/家宽，最快 |
| 云服务器反代 + frp | 云上有 | 云上开 80/443 | 需要 | 追求国内访问速度 |
| 直连公网 IP + DDNS | 需要 | 需要 | 需要 | 家宽有公网 IP 且能解封 |

先测隧道端点的出站连通性，**这一步决定 Tunnel 是否可行**：

```bash
timeout 5 bash -c 'cat < /dev/null > /dev/tcp/region1.v2.argotunnel.com/7844' \
  && echo "TCP_7844_OK" || echo "TCP_7844_BLOCKED"

getent ahostsv4 region1.v2.argotunnel.com      # 必须能返回 IPv4
curl -4 -sI --connect-timeout 5 https://www.cloudflare.com | head -1
```

> `HTTP/2 103` 是 Cloudflare 的 Early Hints，不是错误；要看最终状态码用
> `curl -4 -s -o /dev/null -w "%{http_code}\n" https://www.cloudflare.com`。

### 17.2 域名：阿里云 `.top`

1. 阿里云账号**个人实名** → **域名 → 信息模板 → 创建**（个人身份证），模板实名通过后才能下单与解析；
2. **域名注册** 搜名字选 `.top`，首年约 10 元（续费 30–40 元/年），结算时选已实名模板；
3. 域名状态出现 `serverHold` 说明实名未通过，此时解析不会生效。

备选：GitHub 学生包可领 Namecheap 免费 `.me` 一年（需 `education.github.com` 认证）。

### 17.3 托管到 Cloudflare

1. Cloudflare → **Add a site** → 输入域名 → 套餐 **Free**；
2. 记下分配的两个 NS（形如 `ada.ns.cloudflare.com`）；
3. 阿里云域名列表 → **管理 → DNS 修改 → 自定义 DNS**，填入这两个 NS；
4. 面板状态 `Pending → Active` 通常几分钟到 24 小时。

验证 NS 是否真的切换：

```powershell
Resolve-DnsName bardblog.top -Type NS -Server 1.1.1.1
# 期望返回 *.ns.cloudflare.com；若仍是 dns*.hichina.com，说明 NS 没改成功
```

### 17.4 安装 cloudflared

```bash
sudo mkdir -p --mode=0755 /usr/share/keyrings
curl -fsSL https://pkg.cloudflare.com/cloudflare-main.gpg \
  | sudo tee /usr/share/keyrings/cloudflare-main.gpg >/dev/null
echo 'deb [signed-by=/usr/share/keyrings/cloudflare-main.gpg] https://pkg.cloudflare.com/cloudflared any main' \
  | sudo tee /etc/apt/sources.list.d/cloudflared.list
sudo apt update && sudo apt install -y cloudflared
cloudflared --version
```

### 17.5 授权：证书在宿主机，必须搬到虚拟机

虚拟机没有浏览器，`cloudflared tunnel login` 会打印授权链接，**在宿主机浏览器打开并选择域名**，证书下载到 Windows：

```powershell
Get-ChildItem "$env:USERPROFILE\Downloads\cert*.pem"
scp "$env:USERPROFILE\Downloads\cert.pem" hw@192.168.116.128:~/
```

```bash
mkdir -p ~/.cloudflared
mv ~/cert.pem ~/.cloudflared/cert.pem
chmod 600 ~/.cloudflared/cert.pem
head -3 ~/.cloudflared/cert.pem        # 应含 ARGO TUNNEL TOKEN 字样
cloudflared tunnel list                # 能执行即证书可用
```

### 17.6 创建隧道并绑定域名（必须在站点 Active 之后）

```bash
cloudflared tunnel create blog         # 记下 UUID 与 <UUID>.json 路径
cloudflared tunnel route dns blog blog.bardblog.top
# 期望：Added CNAME blog.bardblog.top which will route to this tunnel tunnelID=<UUID>
```

> 站点还是 `Pending` 时执行 `route dns` 会失败或"看似成功但记录不存在"，务必先确认 `Active`。

### 17.7 配置文件（本次实测必带两个参数）

`~/.cloudflared/config.yml`：

```yaml
tunnel: <UUID>
credentials-file: /home/hw/.cloudflared/<UUID>.json
edge-ip-version: "4"      # 本机 IPv6 只有链路本地地址，无默认路由
protocol: http2           # 7844 TCP 已通，避免 QUIC 在 UDP 上反复试错
ingress:
  - hostname: blog.bardblog.top
    service: http://localhost:80
  - service: http_status:404
```

```bash
cloudflared tunnel --config ~/.cloudflared/config.yml run blog
```

成功标志：连通性预检全 `PASS`，并出现 **4 条** `Registered tunnel connection`（connIndex 0–3，边缘地址 `198.41.192.x`）。

### 17.8 转为系统服务

```bash
sudo mkdir -p /etc/cloudflared
sudo cp ~/.cloudflared/config.yml /etc/cloudflared/config.yml
sudo cp ~/.cloudflared/<UUID>.json /etc/cloudflared/
sudo sed -i 's#credentials-file:.*#credentials-file: /etc/cloudflared/<UUID>.json#' /etc/cloudflared/config.yml

sudo cloudflared service install
sudo systemctl enable --now cloudflared
systemctl status cloudflared --no-pager
journalctl -u cloudflared -n 20 --no-pager
```

> 服务以 root 运行，`credentials-file` 必须指向 `/etc/cloudflared/`，否则启动即失败（`failed to read credentials file`）。若提示服务已存在，先 `sudo cloudflared service uninstall`。

### 17.9 Cloudflare 面板设置

| 位置 | 设置 | 原因 |
|---|---|---|
| SSL/TLS → 概览 | 加密模式 **Full** | Flexible 会造成重定向循环 |
| SSL/TLS → 边缘证书 | 开启 **Always Use HTTPS** | HTTP 强制跳转 |
| Speed → Optimization → Protocol | 可关闭 **HTTP/3 (QUIC)** | 校园网封 UDP 443，浏览器会因 QUIC 失败直接断开 |

### 17.10 验收

```powershell
curl.exe -I https://blog.bardblog.top          # 200/302，响应头含 cf-ray、server: cloudflare
curl.exe -I http://blog.bardblog.top           # 301 → https
```

```bash
sudo reboot                                    # 验证 Docker、容器、cloudflared 三处自启
```

重启后 1 分钟访问域名应为 200。最后关机拍快照 `03-https-ready`。

---

## 十八、域名化阶段的踩坑实录

以下均为本次实际发生的问题，按发生顺序排列，便于下次直接对照。

| # | 现象 | 根因 | 处理 |
|---|---|---|---|
| 1 | `cloudflared tunnel --url http://localhost:80` 返回 **429** | TryCloudflare 临时隧道按出口 IP 限流，校园网共享出口极易触发 | 放弃临时隧道，直接做命名隧道；不要连续重试（会延长限流窗口） |
| 2 | `cloudflared tunnel list` 报找不到证书 | 授权证书被浏览器下载到**宿主机** Windows，不在虚拟机 | `scp` 到 `~/.cloudflared/cert.pem` 并 `chmod 600` |
| 3 | 面板已 `Active`，但 `blog.bardblog.top` 解析 NXDOMAIN（1.1.1.1 / 8.8.8.8 都查不到） | `route dns` 当时没执行成功，**Active 只代表 NS 已接管，不代表记录存在** | 重新 `cloudflared tunnel route dns blog blog.bardblog.top`；或在面板 DNS 手加 `CNAME → <UUID>.cfargotunnel.com`，Proxy 必须为橙色云 |
| 4 | 访问返回 **530** | 隧道 DNS 记录存在，但没有可用的连接器（前台进程按了 Ctrl+C 或服务未装）；或 UUID / ingress hostname 与记录不一致 | `ps aux \| grep cloudflared`、`cloudflared tunnel info blog`、核对 `config.yml` 的 `tunnel:` 与 `hostname:` |
| 5 | 访问返回 **502** | 隧道已连，但回源 `http://localhost:80` 不通：`web` 容器未运行，或 ingress `hostname` 与访问域名不一致 | `docker compose ps`、`curl -I http://127.0.0.1/`、逐字符核对 hostname；改配置后必须重启进程 |
| 6 | `curl.exe -I` 返回 **200**，但 Edge 显示"似乎与 blog.bardblog.top 断开了连接"（`ERR_CONNECTION_CLOSED`） | 校园网丢弃 UDP 443，Edge 优先尝试 QUIC，握手失败后直接判死；`curl` 不尝试 QUIC 所以正常 | 关闭 QUIC：<br>`New-ItemProperty 'HKLM:\SOFTWARE\Policies\Microsoft\Edge' -Name QuicAllowed -Value 0 -PropertyType DWord -Force`<br>以 `edge://policy` 确认值为 false，F12 的 Protocol 列应为 `h2` |
| 7 | 同上，需快速判定是"本机问题"还是"站点问题" | 无法区分网络层与浏览器层 | **手机热点测试**：热点能打开 → 站点与 Cloudflare 正常，问题在校园网/本机链路 |
| 8 | `edge://policy` 出现 `["vpn.csu.edu.cn","[*.]sangfor.com",…]` | 深信服 aTrust 校园 VPN 客户端下发的 Edge 策略；适配器可能显示 `Not Present`，但本地服务/PAC 仍可能生效 | `Get-ItemProperty 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings' \| Select-Object AutoConfigURL, ProxyServer`；有 PAC 就关闭"使用设置脚本"，或退出 aTrust 后重试 |
| 9 | `getent hosts region1.v2.argotunnel.com` 只返回 IPv6 | 本机 IPv6 无默认路由（`ip -6 route` 只有链路本地） | 配置里固定 `edge-ip-version: "4"`；必要时 `protocol: http2` |
| 10 | 宿主机休眠后网站 530、容器 unhealthy、日志时间错乱 | 宿主睡眠 = 虚拟时钟停表 + NAT 会话表失效 + 网络连接被判死 | 休眠前 `虚拟机 → 电源 → 挂起` 或 `docker compose stop && sudo poweroff`；开机自启 + cloudflared `Restart=always` |

### 18.1 浏览器官网访问异常的排查顺序

按"成本从低到高"排列，前 3 步基本能定位：

1. **手机热点访问**：能开 → 站点正常，问题在本机网络链路；
2. **`curl.exe -vI https://域名`**：返回 200 说明服务端正常，把范围锁到浏览器；
3. **干净参数启动 Edge**：`msedge.exe --disable-quic --no-proxy-server --user-data-dir="$env:TEMP\edge-test" <url>`；
4. 关 Edge"安全 DNS"（`edge://settings/privacy`）与"增强 Web 安全性"；
5. 查 `AutoConfigURL`（PAC）与 aTrust 服务；
6. 用 `edge://net-export` 抓包看失败阶段（搜 `ERR_`、`QUIC`）。

### 18.2 尚未完成的一处配置

HTTPS 生效后，邮件（验证码/重置密码）里的链接可能仍是 `http://`，因为后端默认不识别 `X-Forwarded-Proto`。需在 `deploy/docker-compose.yml` 的 `blog.environment` 增加一行：

```yaml
SERVER_FORWARD_HEADERS_STRATEGY: framework
```

然后 `docker compose up -d blog`。此项属于项目文件改动，落地前需确认。

### 18.3 安全与运维底线

- `~/.cloudflared/cert.pem`、`<UUID>.json`、`deploy/.env` **绝不入库**，权限 600；
- 宿主机 `Downloads` 里的 `cert.pem` 用完即删；
- MinIO 默认 `minioadmin`、MySQL root/app 密码、`JWT_SECRET_PROD` 必须是随机强值；
- 只暴露 80（Tunnel 回源用）与 SSH；MinIO 9001、Mailpit 1025/8025 保持绑定 `127.0.0.1`；
- SSH 改密钥登录并禁用密码；
- 定期 `mysqldump` 备份到虚拟机之外。

---

## 十九、本地版本更新推送到服务器的标准流程

本节把“代码推送”和“服务器发布”分成两个阶段：本地先形成可追溯的 Git 提交，服务器再检出同一提交并重建应用镜像。日常更新只替换 `blog` / `web` 容器，**不删除 MySQL、Redis、ES、MinIO 容器及其命名卷，不重建 Cloudflare Tunnel**。

路径与版本约定如下，换环境时只替换对应值：

| 项目 | 约定值 |
|---|---|
| 本地仓库 | `C:\Users\hw\Desktop\My-Blogger\My-Blogger\My-Blogger` |
| 本地与服务器发布分支 | `develop` |
| 远程仓库 | `origin` |
| 服务器 | `hw@192.168.116.128` |
| 服务器源码目录 | `~/apps/My-Blogger` |
| 服务器 Compose 目录 | `~/apps/My-Blogger/deploy` |

> 若服务器源码来自第十三节的压缩包，该目录没有 `.git`，不能直接执行 `git pull`。首次应先备份现有 `deploy/.env`，在 `~/apps` 下用 `git clone` 建立新工作树并切换到 `develop`，恢复 `.env` 后再替换旧源码目录。`.env`、Cloudflare 凭据和服务器私有配置不得随压缩包或 Git 提交覆盖。

### 19.1 本地检查、提交并推送

在宿主机 PowerShell 执行：

```powershell
cd C:\Users\hw\Desktop\My-Blogger\My-Blogger\My-Blogger
git status --short --branch
git diff --check
git diff
```

先完成与本次改动对应的本地测试或构建，确认没有把 `target/`、`frontend/node_modules/`、`frontend/dist/`、日志、上传文件、`.env` 或其他凭据加入提交。然后按文件显式暂存，不直接使用 `git add .`：

```powershell
git add <本次修改的文件>
git diff --cached --check
git diff --cached
git commit -m "清晰描述本次变更"
git pull --rebase origin develop
git push origin develop
git rev-parse --short HEAD
```

记录最后输出的短 SHA，记为 `<发布SHA>`。若 `pull --rebase` 出现冲突，先解决冲突并完成 rebase，确认测试仍通过后再推送；不要用强制推送覆盖远程分支。

### 19.2 服务器更新前检查与版本对齐

从宿主机登录服务器：

```powershell
ssh hw@192.168.116.128
```

以下命令改在 Ubuntu 虚拟机执行：

```bash
cd ~/apps/My-Blogger
git status --short --branch
git rev-parse --short HEAD
docker compose -f deploy/docker-compose.yml ps
```

记录这里的旧短 SHA，记为 `<回滚SHA>`。若 Git 显示已跟踪文件有本地修改，先核对并妥善处理，**不要直接 `git reset --hard` 或强行覆盖**；`deploy/.env` 应保持在服务器本地且权限为 `600`。

若本次包含数据库迁移，更新前先备份：

```bash
cd ~/apps/My-Blogger/deploy
docker compose exec -T mysql sh -c \
  'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction csulzc_blogdb_prod' \
  > "$HOME/blog-before-$(date +%Y%m%d-%H%M%S).sql"
```

确认备份文件非空后，再拉取指定发布版本：

```bash
cd ~/apps/My-Blogger
git pull --ff-only origin develop
git rev-parse --short HEAD
```

服务器输出必须与 19.1 的 `<发布SHA>` 一致。`--ff-only` 可避免服务器产生意外合并提交；若命令被拒绝，停止发布并先排查分支分叉。

### 19.3 按需重建并替换应用容器

前后端都有改动，或无法确认影响面时，统一重建两个应用服务：

```bash
cd ~/apps/My-Blogger/deploy
docker compose build blog web
docker compose up -d --no-deps --force-recreate blog web
```

确认只改了一端时，可将两条命令末尾的服务名缩减为 `blog` 或 `web`。日常更新不需要 `--no-cache`；只有构建缓存损坏或依赖层异常时才单独使用。`--no-deps` 用于避免应用更新连带重建中间件，`--force-recreate` 用于确保新镜像和 Compose 配置实际生效。

以下操作不属于常规应用更新，必须单独评估影响面：修改 `deploy/es/Dockerfile`、升级 MySQL/Redis/ES/MinIO 镜像、调整命名卷、执行数据库结构迁移或修改 Cloudflare 配置。

**任何时候都不要用 `docker compose down -v`、`docker volume rm` 或带 `--volumes` 的清理命令处理发布失败**，这些命令可能删除数据库、索引、对象存储和用户上传数据。

### 19.4 发布验收

先在服务器确认容器、日志和本机回源：

```bash
cd ~/apps/My-Blogger/deploy
docker compose ps
docker compose logs --tail=200 blog
curl -fsS http://127.0.0.1/actuator/health
curl -I http://127.0.0.1/
systemctl is-active cloudflared
```

验收标准：`blog` 为 `healthy`，`web` 为 `running`，MySQL/Redis/ES 保持正常；日志没有 Flyway 迁移失败、Bean 创建失败或持续异常；健康接口返回 `{"status":"UP"}`；首页返回 200 或预期跳转；`cloudflared` 为 `active`。

再从宿主机 PowerShell 验证公网链路：

```powershell
curl.exe -I https://blog.bardblog.top
curl.exe -fsS https://blog.bardblog.top/actuator/health
```

最后在浏览器验证本次实际改动对应的页面与操作，例如登录、发布/浏览文章、图片上传或搜索。只看首页 200 不能证明本次功能更新成功。

### 19.5 回滚与收尾

小问题优先在本地修复，或使用 `git revert <问题提交>` 生成新的回滚提交，再按 19.1–19.4 发布，避免直接改写共享分支历史。

需要立即恢复旧应用时，在服务器按更新前记录的 `<回滚SHA>` 临时检出并重建：

```bash
cd ~/apps/My-Blogger
git switch --detach <回滚SHA>
cd deploy
docker compose build blog web
docker compose up -d --no-deps --force-recreate blog web
```

回滚后重复 19.4 验收。临时回滚会进入 detached HEAD 状态，下次正常发布前先 `git switch develop`，再执行 `git pull --ff-only origin develop`。

若新版本已经执行过数据库迁移，回滚代码前必须确认迁移是否可逆；不可逆迁移不能仅靠切回旧提交解决，应使用更新前备份制定恢复方案。发布稳定后，可清理不再需要的旧构建缓存，但不得清理仍在使用的镜像和命名卷。
