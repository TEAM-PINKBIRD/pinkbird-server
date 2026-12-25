# Pinkbird 서버 설계문서

> 상태: **AWS 구축 완료, 첫 배포 전**. 구성이 바뀌면 이 문서도 함께 수정합니다.
>
> 이 저장소는 공개 저장소입니다. AWS 계정 ID, 서버 IP, RDS 엔드포인트, 비밀번호는 이 문서에 적지 않습니다.

## 1. 전체 구조

```mermaid
flowchart LR
    user[사용자] -->|80, 443| caddy
    subgraph vpc["VPC 10.0.0.0/16 (서울)"]
        subgraph public["퍼블릭 서브넷"]
            subgraph ec2["EC2"]
                caddy[Caddy] -->|8080| app[Spring Boot]
            end
        end
        subgraph private["프라이빗 서브넷"]
            rds[(RDS MySQL)]
        end
        app -->|3306| rds
    end
    app --> s3[(S3)]
    gha[GitHub Actions] -->|이미지 push| ecr[ECR]
    gha -->|배포 명령| ssm[Systems Manager]
    ssm --> ec2
    ecr -->|이미지 pull| ec2
```

| 리소스 | 설정 | 이유 |
| --- | --- | --- |
| 리전 | `ap-northeast-2` (서울) | 사용자와 가까움 |
| EC2 | Amazon Linux 2023 x86_64, `t3.small`(2GB), gp3 20GB, 탄력적 IP | 1GB 메모리로는 Spring Boot와 Caddy를 함께 돌리기 빠듯함 |
| RDS | MySQL 8.4, `db.t4g.micro`, gp3 20GB, 단일 AZ, 퍼블릭 액세스 **아니요** | 초기 규모에 맞춘 최소 구성 |
| S3 | 퍼블릭 액세스 모두 차단 | 업로드와 조회는 서버가 발급한 presigned URL로 처리 |
| ECR | 프라이빗 저장소 `pinkbird-server` | IAM 역할로 인증하므로 별도 비밀번호가 필요 없음 |

## 2. 네트워크 (VPC)

VPC `pinkbird-vpc`: `10.0.0.0/16`, DNS 호스트 이름 활성화

| 서브넷 | CIDR | 가용 영역 | 용도 |
| --- | --- | --- | --- |
| `pinkbird-subnet-public1-ap-northeast-2a` | `10.0.0.0/20` | 2a | EC2 |
| `pinkbird-subnet-public2-ap-northeast-2c` | `10.0.16.0/20` | 2c | 예비 (추후 로드밸런서) |
| `pinkbird-subnet-private1-ap-northeast-2a` | `10.0.128.0/20` | 2a | RDS |
| `pinkbird-subnet-private2-ap-northeast-2c` | `10.0.144.0/20` | 2c | RDS 서브넷 그룹용 |

| 라우팅 테이블 | 경로 | 연결 서브넷 |
| --- | --- | --- |
| `pinkbird-rtb-public` | `10.0.0.0/16` → local, `0.0.0.0/0` → 인터넷 게이트웨이 | public1, public2 |
| `pinkbird-rtb-private1-ap-northeast-2a` | `10.0.0.0/16` → local | private1 |
| `pinkbird-rtb-private2-ap-northeast-2c` | `10.0.0.0/16` → local | private2 |

- RDS 서브넷 그룹은 가용 영역이 2개 이상 필요해서 프라이빗 서브넷을 2개 만듭니다.
- 프라이빗 서브넷에는 외부로 나갈 일이 없는 RDS만 있으므로 NAT 게이트웨이는 만들지 않습니다.

## 3. 보안 그룹

### `pinkbird-ec2-sg`

| 방향 | 포트 | 대상 | 이유 |
| --- | --- | --- | --- |
| 인바운드 | TCP 80 | `0.0.0.0/0` | HTTP, 인증서 발급, HTTPS 리다이렉트 |
| 인바운드 | TCP 443 | `0.0.0.0/0` | HTTPS |
| 아웃바운드 | 전체 | `0.0.0.0/0` | ECR, SSM, S3, RDS 접근 |

- **22번(SSH)은 열지 않습니다.** 서버 접속은 Session Manager로 하므로 `.pem` 키를 공유할 필요가 없습니다.
- **8080번도 열지 않습니다.** Spring Boot는 Caddy를 통해서만 접근할 수 있습니다.

### `pinkbird-rds-sg`

| 방향 | 포트 | 대상 | 이유 |
| --- | --- | --- | --- |
| 인바운드 | TCP 3306 | `pinkbird-ec2-sg` | EC2에서만 DB 접근 허용 |

## 4. 권한 (IAM)

AWS 액세스 키는 **발급하지 않습니다.** 서버와 GitHub Actions 모두 역할로 임시 자격 증명을 받습니다.

### 4.1 EC2 역할 `pinkbird-ec2-role`

AWS 관리형 정책 `AmazonSSMManagedInstanceCore`, `AmazonEC2ContainerRegistryReadOnly`와 아래 인라인 정책을 연결합니다. `<ACCOUNT_ID>`와 `<BUCKET>`은 콘솔에 입력할 때 바꿉니다.

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": "ssm:GetParametersByPath",
      "Resource": "arn:aws:ssm:ap-northeast-2:<ACCOUNT_ID>:parameter/pinkbird/prod*"
    },
    {
      "Effect": "Allow",
      "Action": ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"],
      "Resource": "arn:aws:s3:::<BUCKET>/*"
    }
  ]
}
```

### 4.2 GitHub Actions 역할 `pinkbird-github-deploy-role`

1. IAM 자격 증명 공급자 추가: OpenID Connect, URL `https://token.actions.githubusercontent.com`, 대상 `sts.amazonaws.com`
2. 아래 신뢰 정책으로 역할을 생성합니다. 이 저장소의 `dev` 브랜치에서 실행된 워크플로만 사용할 수 있습니다.

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Principal": {
        "Federated": "arn:aws:iam::<ACCOUNT_ID>:oidc-provider/token.actions.githubusercontent.com"
      },
      "Action": "sts:AssumeRoleWithWebIdentity",
      "Condition": {
        "StringEquals": {
          "token.actions.githubusercontent.com:aud": "sts.amazonaws.com",
          "token.actions.githubusercontent.com:sub": "repo:TEAM-PINKBIRD@372131316/pinkbird-server@1507395607:ref:refs/heads/dev"
        }
      }
    }
  ]
}
```

> `sub`에 숫자 ID가 들어가는 것은 2026-07-15 이후 생성된 저장소에 적용되는 [GitHub의 새 형식](https://docs.github.com/en/actions/reference/security/oidc)입니다. ID가 없는 예전 예제를 그대로 쓰면 인증에 실패합니다.

3. 권한 정책:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": "ecr:GetAuthorizationToken",
      "Resource": "*"
    },
    {
      "Effect": "Allow",
      "Action": [
        "ecr:BatchCheckLayerAvailability",
        "ecr:BatchGetImage",
        "ecr:GetDownloadUrlForLayer",
        "ecr:InitiateLayerUpload",
        "ecr:UploadLayerPart",
        "ecr:CompleteLayerUpload",
        "ecr:PutImage"
      ],
      "Resource": "arn:aws:ecr:ap-northeast-2:<ACCOUNT_ID>:repository/pinkbird-server"
    },
    {
      "Effect": "Allow",
      "Action": "ssm:SendCommand",
      "Resource": [
        "arn:aws:ssm:ap-northeast-2::document/AWS-RunShellScript",
        "arn:aws:ec2:ap-northeast-2:<ACCOUNT_ID>:instance/<INSTANCE_ID>"
      ]
    },
    {
      "Effect": "Allow",
      "Action": "ssm:GetCommandInvocation",
      "Resource": "*"
    }
  ]
}
```

## 5. 환경변수와 비밀값

애플리케이션 설정은 SSM Parameter Store에 저장하고, 배포할 때 EC2가 읽어 컨테이너에 전달합니다. 값을 바꾼 뒤에는 CD를 다시 실행해야 반영됩니다. 새 환경변수도 `/pinkbird/prod/변수명`으로 추가하면 자동으로 전달됩니다.

| 이름 | 유형 | 값 |
| --- | --- | --- |
| `/pinkbird/prod/DB_URL` | String | `jdbc:mysql://<RDS 엔드포인트>:3306/pinkbird` |
| `/pinkbird/prod/DB_USERNAME` | String | DB 사용자명 |
| `/pinkbird/prod/DB_PASSWORD` | SecureString | DB 비밀번호 |
| `/pinkbird/prod/SITE_ADDRESS` | String | API 도메인. 도메인이 생긴 뒤 추가 |

GitHub 저장소에는 Settings → Secrets and variables → Actions에 다음 두 값만 등록합니다. 역할 ARN은 비밀번호는 아니지만, 계정 ID가 공개 로그에 남지 않도록 Secret으로 둡니다.

| 이름 | 등록 위치 | 값 |
| --- | --- | --- |
| `AWS_DEPLOY_ROLE_ARN` | Secrets | `pinkbird-github-deploy-role`의 ARN |
| `EC2_INSTANCE_ID` | Variables | EC2 인스턴스 ID |

## 6. CI/CD

| 구분 | 실행 시점                           | 하는 일 |
| --- |-------------------------------------| --- |
| CI (`ci.yml`) | `dev`, `main` 대상 PR과 push        | 브랜치 흐름, 코드 포맷, 빌드, 테스트 확인 |
| CD (`cd.yml`) | `dev` push 또는 `dev`에서 수동 실행 | 빌드와 테스트 → 이미지 생성 → ECR push → EC2 배포 |

EC2에서는 `deploy/deploy.sh`가 새 컨테이너를 띄우고 최대 약 2분(응답 지연 시 최대 약 4분) 동안 `/api/health`를 확인합니다. 실패하면 이전 컨테이너를 다시 실행하고 워크플로를 실패로 표시합니다.

- 컨테이너를 교체하는 동안 **짧은 중단**이 있습니다.
- 롤백은 컨테이너만 되돌립니다. DB 스키마 변경은 되돌리지 않습니다.

### HTTPS

`SITE_ADDRESS`가 없으면 HTTP로만 동작합니다. HTTPS로 배포된 웹에서는 HTTP API를 호출할 수 없으므로(mixed content), 프론트엔드 연동 전에 도메인이 필요합니다. 도메인의 A 레코드를 탄력적 IP로 연결하고 `SITE_ADDRESS`를 추가한 뒤 CD를 다시 실행하면 Caddy가 인증서를 발급하고 갱신합니다.

## 7. 운영 방법

- **서버 접속:** EC2 콘솔 → 인스턴스 선택 → 연결 → Session Manager
- **로그 확인:** `sudo docker logs --tail 200 -f pinkbird-app`
- **배포 실패 원인 확인:** 먼저 Actions 로그를 확인합니다. 앱이나 Caddy가 뜨지 않은 경우에는 `sudo cat /opt/pinkbird/last-failure.log`로 자세한 로그를 봅니다. (Actions 로그는 공개되므로 컨테이너 로그는 서버에만 남깁니다)
- **로컬에서 DB 접속:** AWS CLI와 Session Manager 플러그인을 설치하고 아래 명령을 실행한 뒤 `localhost:13306`으로 접속합니다. AWS CLI 로그인은 `aws login`을 사용해 액세스 키 없이 진행합니다.

```bash
aws ssm start-session --region ap-northeast-2 --target <INSTANCE_ID> \
  --document-name AWS-StartPortForwardingSessionToRemoteHost \
  --parameters '{"host":["<RDS 엔드포인트>"],"portNumber":["3306"],"localPortNumber":["13306"]}'
```

## 8. 구축 체크리스트

### 계정
- [x] 팀 공용 이메일로 계정 생성, 루트 사용자 MFA 설정, 루트 액세스 키가 없는지 확인
- [ ] 서버나 DB에 접속할 팀원의 IAM 사용자 생성 및 MFA 설정. `aws login`과 Session Manager를 쓸 수 있도록 `AdministratorAccess`가 연결된 `pinkbird-admin` 그룹에 추가 (루트 계정과 비밀번호는 공유하지 않음)
- [ ] AWS Budgets로 월 예산 알림 설정
- [ ] 무료 플랜의 크레딧 잔액과 만료일 확인. 무료 플랜은 크레딧 소진 또는 가입 6개월 후 종료되므로 서비스 유지 계획에 맞춰 유료 전환 여부 결정

### 네트워크와 데이터
- [x] 2장대로 VPC, 서브넷, 인터넷 게이트웨이, 라우팅 테이블 생성
- [x] 3장대로 보안 그룹 생성
- [x] RDS 서브넷 그룹(private1, private2)과 RDS 생성. 초기 데이터베이스 이름은 `pinkbird`, 자동 백업과 삭제 방지 활성화
- [x] S3 버킷 생성. 브라우저에서 직접 업로드한다면 프론트엔드 도메인으로 CORS 설정

### 서버
- [x] ECR 저장소 생성, 최근 이미지 10개만 남기는 수명 주기 정책 추가
- [x] 4.1의 EC2 역할 생성
- [x] EC2 생성: `pinkbird-subnet-public1-ap-northeast-2a`, **퍼블릭 IP 자동 할당 활성화** (첫 부팅 때 Docker를 설치하려면 인터넷 연결이 필요), 키 페어 없음, `pinkbird-ec2-role` 연결, 아래 사용자 데이터 입력
- [x] 메타데이터 옵션에서 IMDSv2 필수, 응답 홉 제한 2 확인 (컨테이너가 역할로 S3에 접근하는 데 필요)
- [x] 탄력적 IP 연결
- [x] Session Manager로 접속해 `docker --version` 확인

```bash
#!/bin/bash
dnf install -y docker
systemctl enable --now docker
dd if=/dev/zero of=/swapfile bs=1M count=2048
chmod 600 /swapfile
mkswap /swapfile
swapon /swapfile
echo '/swapfile none swap sw 0 0' >> /etc/fstab
```

### 배포
- [x] 5장의 Parameter Store 값 등록
- [x] 4.2의 OIDC 공급자와 배포 역할 생성
- [x] GitHub Secret과 Variable 등록
- [ ] `dev` 병합 후 CD 성공, `http://<탄력적 IP>/api/health` 응답 확인
- [ ] 외부에서 22, 8080, 3306 포트에 접속되지 않는지 확인

## 9. 팀에서 정할 것

- API 도메인을 어떻게 마련할지
- DB 스키마 관리 방식. 현재 `ddl-auto: none`이라 테이블이 자동 생성되지 않으므로 첫 엔티티 배포 전에 Flyway 도입 여부를 정해야 합니다.
- 별도 개발 서버가 필요한지. 현재는 비용을 고려해 `dev`가 배포되는 운영 서버 1대만 둡니다.
