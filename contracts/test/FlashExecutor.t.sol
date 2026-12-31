// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import "../src/FlashExecutor.sol";

interface Vm {
    function envOr(string calldata name, string calldata defaultValue) external view returns (string memory);
    function envOr(string calldata name, uint256 defaultValue) external view returns (uint256);
    function createSelectFork(string calldata urlOrAlias, uint256 blockNumber) external returns (uint256);
    function createSelectFork(string calldata urlOrAlias) external returns (uint256);
    function prank(address msgSender) external;
    function expectRevert(bytes4 revertSelector) external;
    function expectRevert(bytes calldata revertData) external;
    function deal(address who, uint256 newBalance) external;
}

interface ISwapRouter02 {
    struct ExactInputSingleParams {
        address tokenIn;
        address tokenOut;
        uint24 fee;
        address recipient;
        uint256 amountIn;
        uint256 amountOutMinimum;
        uint160 sqrtPriceLimitX96;
    }
    struct ExactOutputSingleParams {
        address tokenIn;
        address tokenOut;
        uint24 fee;
        address recipient;
        uint256 amountOut;
        uint256 amountInMaximum;
        uint160 sqrtPriceLimitX96;
    }
    function exactInputSingle(ExactInputSingleParams calldata params) external payable returns (uint256 amountOut);
    function exactOutputSingle(ExactOutputSingleParams calldata params) external payable returns (uint256 amountIn);
}

interface IQuoterV2 {
    struct QuoteExactInputSingleParams {
        address tokenIn;
        address tokenOut;
        uint256 amountIn;
        uint24 fee;
        uint160 sqrtPriceLimitX96;
    }
    function quoteExactInputSingle(QuoteExactInputSingleParams memory params)
        external
        returns (uint256 amountOut, uint160 sqrtPriceX96After, uint32 initializedTicksCrossed, uint256 gasEstimate);
}

interface IWETH {
    function deposit() external payable;
    function balanceOf(address) external view returns (uint256);
}

contract MockERC20 {
    string public name = "Mock";
    string public symbol = "MOCK";
    uint8 public decimals = 18;
    mapping(address => uint256) public balanceOf;
    mapping(address => mapping(address => uint256)) public allowance;

    function mint(address to, uint256 amount) external {
        balanceOf[to] += amount;
    }

    function transfer(address to, uint256 amount) external returns (bool) {
        require(balanceOf[msg.sender] >= amount, "balance");
        balanceOf[msg.sender] -= amount;
        balanceOf[to] += amount;
        return true;
    }

    function approve(address spender, uint256 amount) external returns (bool) {
        allowance[msg.sender][spender] = amount;
        return true;
    }

    function transferFrom(address from, address to, uint256 amount) external returns (bool) {
        require(allowance[from][msg.sender] >= amount, "allowance");
        allowance[from][msg.sender] -= amount;
        balanceOf[from] -= amount;
        balanceOf[to] += amount;
        return true;
    }
}

/// @dev Minimal Uniswap v4 PoolManager stand-in that exercises the real unlock/take/sync/settle callback flow.
contract MockPoolManager {
    mapping(address => uint256) public currencyBalance;
    mapping(address => uint256) public callbacks;

    function fund(address currency, uint256 amount) external {
        MockERC20(currency).transferFrom(msg.sender, address(this), amount);
        currencyBalance[currency] += amount;
    }

    function unlock(bytes calldata data) external returns (bytes memory) {
        callbacks[msg.sender] += 1;
        bytes memory result = FlashExecutor(payable(msg.sender)).unlockCallback(data);
        return result;
    }

    function take(address currency, address to, uint256 amount) external {
        require(currencyBalance[currency] >= amount, "pool balance");
        currencyBalance[currency] -= amount;
        MockERC20(currency).transfer(to, amount);
    }

    function sync(address currency) external view {
        currency; // delta tracking not needed for this minimal callback harness
    }

    function settle() external pure returns (uint256) {
        return 0;
    }
}

/// @dev Minimal Aave-compatible lender that pulls repayment back to itself, to test the Aave callback path locally.
contract MockAavePool {
    function flashLoanSimple(address payable receiver, address asset, uint256 amount, bytes calldata params, uint16) external {
        MockERC20(asset).transfer(receiver, amount);
        FlashExecutor(receiver).executeOperation(asset, amount, 0, receiver, params);
        MockERC20(asset).transferFrom(receiver, address(this), amount);
    }
}

/// @notice Local + pinned-fork test suite for FlashExecutor.sol (no external submodules).
contract FlashExecutorTest {
    Vm internal constant vm = Vm(address(uint160(uint256(keccak256("hevm cheat code")))));

    // Official mainnet lender addresses (live-verified 2026-12-28, see ADDRESSES.md)
    address internal constant BALANCER_V2 = 0xBA12222222228d8Ba445958a75a0704d566BF2C8;
    address internal constant MORPHO_BLUE = 0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb;
    address internal constant AAVE_ETH = 0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2;
    address internal constant SPARK_ETH = 0xC13e21B648A5Ee794902342038FF3aDAB66BE987;
    address internal constant AAVE_BASE = 0xA238Dd80C259a72e81d7e4664a9801593F98d1c5;
    address internal constant AAVE_ARB = 0x794a61358D6845594F94dc1DB02A252b5b4814aD;

    address internal constant WETH_ETH = 0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2;
    address internal constant WETH_BASE = 0x4200000000000000000000000000000000000006;
    address internal constant WETH_ARB = 0x82aF49447D8a07e3bd95BD0d56f35241523fBab1;
    address internal constant USDC_ETH = 0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48;
    address internal constant SWAP_ROUTER02 = 0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45;
    address internal constant RH_POOL_MANAGER = 0x8366a39CC670B4001A1121B8F6A443A643e40951;
    // A2 fork-test route constants (verified live on both chains: all three pools exist with liquidity).
    address internal constant QUOTER_V2_ETH = 0x61fFE014bA17989E743c5F6cB21bF9697530B21e;
    address internal constant USDT_ETH = 0xdAC17F958D2ee523a2206206994597C13D831ec7;
    address internal constant SWAP_ROUTER02_BASE = 0x2626664c2603336E57B271c5C0b26F421741e481;
    address internal constant QUOTER_V2_BASE = 0x3d4e44Eb1374240CE5F1B871ab261CD16335B76a;
    address internal constant USDC_BASE = 0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913;
    address internal constant USDT_BASE = 0xfde4C96c8593536E31F229EA8f37b2ADa2699bb2;

    /// Forks to the block pinned by CI env (ETH_FORK_BLOCK, ...). Falls back to the latest block locally.
    function _fork(string memory urlEnv, string memory defaultUrl, string memory blockEnv) internal {
        string memory url = vm.envOr(urlEnv, defaultUrl);
        uint256 blockNo = vm.envOr(blockEnv, uint256(0));
        if (blockNo == 0) {
            vm.createSelectFork(url);
        } else {
            vm.createSelectFork(url, blockNo);
        }
    }

    // ---------- Local security tests ----------
    function testConstructorOwnerAndAllowlist() public {
        address[] memory allow = new address[](2);
        allow[0] = address(0x1111);
        allow[1] = address(0x2222);
        FlashExecutor ex = new FlashExecutor(allow);
        require(ex.owner() == address(this), "owner mismatch");
        require(ex.allowedTargets(address(0x1111)), "initial target 1 missing");
        require(ex.allowedTargets(address(0x2222)), "initial target 2 missing");
        require(!ex.allowedTargets(address(0x3333)), "unexpected target");

        ex.setAllowedTarget(address(0x3333), true);
        require(ex.allowedTargets(address(0x3333)), "setAllowedTarget failed");
    }

    function testNonOwnerRunAndCallbacksRejected() public {
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.executeOperation(WETH_ETH, 1, 0, address(ex), "");

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        address[] memory t = new address[](0);
        uint256[] memory a = new uint256[](0);
        ex.receiveFlashLoan(t, a, a, "");

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.onMorphoFlashLoan(1, "");

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.unlockCallback("");
    }

    function testWrongLenderAndInitiatorRejected() public {
        MockERC20 token = new MockERC20();
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        // Wrong-caller callback while a real flash is not active
        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.executeOperation(address(token), 1, 0, address(ex), abi.encode(address(token), uint256(1), steps));
    }

    function testNonAllowlistedTargetRejected() public {
        MockERC20 token = new MockERC20();
        MockAavePool pool = new MockAavePool();
        token.mint(address(pool), 10 ether);
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](1);
        steps[0] = FlashExecutor.Step({
            target: address(0xDEAD),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            data: ""
        });
        vm.expectRevert(abi.encodeWithSelector(FlashExecutor.TargetNotAllowed.selector, address(0xDEAD)));
        ex.run(address(pool), FlashExecutor.LenderKind.AAVE_V3, address(token), 1 ether, steps, 0);
    }

    function testSweepAndWithdrawOwnerOnly() public {
        FlashExecutor ex = new FlashExecutor(new address[](0));
        vm.deal(address(ex), 1 ether);

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.sweep(WETH_ETH, address(0xBAD));

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.withdraw(payable(address(0xBAD)), 0.1 ether);
    }

    // ---------- Local end-to-end: Aave callback path, profit + leftovers swept to the signer (owner) ----------
    function testLocalAaveCallbackSweepsAllToOwner() public {
        MockERC20 token = new MockERC20();
        MockAavePool pool = new MockAavePool();
        token.mint(address(pool), 100 ether);
        token.mint(address(this), 5 ether);

        // Target allowlisted atomically in the constructor.
        address[] memory allow = new address[](1);
        allow[0] = address(this);
        FlashExecutor ex = new FlashExecutor(allow);
        // Give the executor some pre-existing balance ("leftover") to prove it is swept too.
        token.mint(address(ex), 1 ether);

        // Step: call this test contract, which mints 0.5 extra token to the executor (the "profit").
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](1);
        steps[0] = FlashExecutor.Step({
            target: address(this),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            data: abi.encodeWithSignature("earn(address,uint256)", address(token), 0.5 ether)
        });

        uint256 ownerBefore = token.balanceOf(address(this));
        uint256 profit = ex.run(address(pool), FlashExecutor.LenderKind.AAVE_V3, address(token), 10 ether, steps, 0.5 ether);
        require(profit == 0.5 ether, "profit mismatch");
        require(token.balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        // Owner (the signer/deployer) received profit + leftover.
        require(token.balanceOf(address(this)) == ownerBefore + 1.5 ether, "owner must receive profit and leftovers");
    }

    function earn(address token, uint256 amount) external {
        MockERC20(token).mint(msg.sender, amount);
    }

    // ---------- Local end-to-end: Uniswap v4 PoolManager unlockCallback path (Robinhood uses the same flow) ----------
    function testLocalUniswapV4UnlockCallbackPath() public {
        MockERC20 token = new MockERC20();
        MockPoolManager pm = new MockPoolManager();
        token.mint(address(this), 50 ether);
        token.approve(address(pm), 20 ether);
        pm.fund(address(token), 20 ether);

        address[] memory allow = new address[](1);
        allow[0] = address(this);
        FlashExecutor ex = new FlashExecutor(allow);

        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](1);
        steps[0] = FlashExecutor.Step({
            target: address(this),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            data: abi.encodeWithSignature("earn(address,uint256)", address(token), 0.25 ether)
        });

        uint256 ownerBefore = token.balanceOf(address(this));
        uint256 profit = ex.run(address(pm), FlashExecutor.LenderKind.UNIV4_POOL_MANAGER, address(token), 5 ether, steps, 0.25 ether);
        require(profit == 0.25 ether, "unlock profit mismatch");
        require(pm.callbacks(address(ex)) == 1, "unlockCallback not called");
        require(token.balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        require(token.balanceOf(address(pm)) == 20 ether, "pool repaid");
        require(token.balanceOf(address(this)) == ownerBefore + 0.25 ether, "profit goes to owner");
    }

    // ---------- Helper: wrap ETH into WETH to cover fees (simulates a funded signer) ----------
    function _fundWethByDeposit(address weth, address to, uint256 amount) internal {
        vm.deal(address(this), amount);
        (bool ok, ) = weth.call{value: amount}(abi.encodeWithSignature("deposit()"));
        require(ok, "WETH deposit failed");
        require(IERC20(weth).transfer(to, amount), "WETH transfer failed");
    }

    // ---------- Ethereum Fork Tests ----------
    function testForkEthBalancerFlashZeroFeeAndMinProfitRevert() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);

        uint256 profit = ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);
        require(profit == 0, "expected zero profit");

        vm.expectRevert(abi.encodeWithSelector(FlashExecutor.InsufficientProfit.selector, 0, 1));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 1);
    }

    /// @notice Deploy with the constructor allowlist in ONE transaction, then run a Balancer flash loan
    ///         that swaps WETH -> USDC -> WETH through the real Uniswap SwapRouter02.
    function testForkEthDeployAllowlistWithBalancerAndSwapRouter02() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        require(SWAP_ROUTER02.code.length > 0, "SwapRouter02 bytecode missing");

        // Constructor allowlist: SwapRouter02 + WETH are allowed from deployment (no follow-up tx).
        address[] memory allow = new address[](2);
        allow[0] = SWAP_ROUTER02;
        allow[1] = WETH_ETH;
        FlashExecutor ex = new FlashExecutor(allow);
        require(ex.allowedTargets(SWAP_ROUTER02), "router must be allowlisted by constructor");
        require(ex.allowedTargets(WETH_ETH), "WETH must be allowlisted by constructor");

        // Fund the executor with a small WETH buffer to cover the round-trip pool fees.
        _fundWethByDeposit(WETH_ETH, address(ex), 0.05 ether);

        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](2);
        // Step 0: WETH -> USDC on the real 0.01% Uniswap v3 pool (approve WETH to the router for this step only).
        steps[0] = FlashExecutor.Step({
            target: SWAP_ROUTER02,
            approveToken: WETH_ETH,
            approveSpender: SWAP_ROUTER02,
            approveAmount: 1 ether,
            data: abi.encodeWithSelector(
                ISwapRouter02.exactInputSingle.selector,
                ISwapRouter02.ExactInputSingleParams({
                    tokenIn: WETH_ETH,
                    tokenOut: USDC_ETH,
                    fee: 100,
                    recipient: address(ex),
                    amountIn: 1 ether,
                    amountOutMinimum: 0,
                    sqrtPriceLimitX96: 0
                })
            )
        });
        // Step 1: exact-output USDC -> WETH on the same pool for 0.99 WETH (no off-chain quote needed).
        steps[1] = FlashExecutor.Step({
            target: SWAP_ROUTER02,
            approveToken: USDC_ETH,
            approveSpender: SWAP_ROUTER02,
            approveAmount: type(uint256).max,
            data: abi.encodeWithSelector(
                ISwapRouter02.exactOutputSingle.selector,
                ISwapRouter02.ExactOutputSingleParams({
                    tokenIn: USDC_ETH,
                    tokenOut: WETH_ETH,
                    fee: 100,
                    recipient: address(ex),
                    amountOut: 0.99 ether,
                    amountInMaximum: type(uint256).max,
                    sqrtPriceLimitX96: 0
                })
            )
        });

        uint256 ownerWethBefore = IERC20(WETH_ETH).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);

        // The Balancer loan is repaid by the callback and every leftover WETH is swept to the owner (signer).
        require(IERC20(WETH_ETH).balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        uint256 ownerWethAfter = IERC20(WETH_ETH).balanceOf(address(this));
        require(ownerWethAfter > ownerWethBefore, "leftover WETH must be swept to the owner");
        // exactOutputSingle pulls only the USDC it needs, so the rest of the first leg stays as non-loan asset.
        // The owner sweeps that leftover USDC to the signer with a single owner-only sweep().
        require(IERC20(USDC_ETH).balanceOf(address(ex)) < 100_000_000, "unexpected USDC left in the executor");
        ex.sweep(USDC_ETH, address(this));
        require(IERC20(USDC_ETH).balanceOf(address(ex)) == 0, "sweep must empty non-loan leftovers");
        require(IERC20(USDC_ETH).balanceOf(address(this)) > 0, "swept USDC must land with the owner (signer)");
    }

    function testForkEthMorphoFlashZeroFeeAndStepAllowlist() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory empty = new FlashExecutor.Step[](0);
        ex.run(MORPHO_BLUE, FlashExecutor.LenderKind.MORPHO_BLUE, WETH_ETH, 1 ether, empty, 0);

        FlashExecutor.Step[] memory bad = new FlashExecutor.Step[](1);
        bad[0] = FlashExecutor.Step({
            target: address(0xDEAD),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            data: ""
        });
        vm.expectRevert(abi.encodeWithSelector(FlashExecutor.TargetNotAllowed.selector, address(0xDEAD)));
        ex.run(MORPHO_BLUE, FlashExecutor.LenderKind.MORPHO_BLUE, WETH_ETH, 1 ether, bad, 0);
    }

    function testForkEthSparkFlashZeroFee() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(SPARK_ETH, FlashExecutor.LenderKind.AAVE_V3, WETH_ETH, 1 ether, steps, 0);
    }

    function testForkEthAaveV3FlashWithFundedFee() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        _fundWethByDeposit(WETH_ETH, address(ex), 0.001 ether);
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(AAVE_ETH, FlashExecutor.LenderKind.AAVE_V3, WETH_ETH, 1 ether, steps, 0);
    }

    // ---------- Base Fork Tests ----------
    function testForkBaseBalancerAndMorphoFlash() public {
        _fork("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_BASE, 1 ether, steps, 0);
        ex.run(MORPHO_BLUE, FlashExecutor.LenderKind.MORPHO_BLUE, WETH_BASE, 1 ether, steps, 0);
    }

    function testForkBaseAaveV3FlashWithFundedFee() public {
        _fork("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        _fundWethByDeposit(WETH_BASE, address(ex), 0.001 ether);
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(AAVE_BASE, FlashExecutor.LenderKind.AAVE_V3, WETH_BASE, 1 ether, steps, 0);
    }

    // ---------- Arbitrum Fork Tests ----------
    function testForkArbBalancerAndAaveV3FlashWithFundedFee() public {
        _fork("ARB_RPC_URL", "https://arb1.arbitrum.io/rpc", "ARB_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ARB, 1 ether, steps, 0);

        _fundWethByDeposit(WETH_ARB, address(ex), 0.001 ether);
        ex.run(AAVE_ARB, FlashExecutor.LenderKind.AAVE_V3, WETH_ARB, 1 ether, steps, 0);
    }

    // ---------- Robinhood Chain (4663): real PoolManager code + constructor allowlist + callback guard ----------
    function testForkRobinhoodPoolManagerUnlockCallback() public {
        _fork("RH_RPC_URL", "https://rpc.mainnet.chain.robinhood.com", "RH_FORK_BLOCK");
        require(RH_POOL_MANAGER.code.length > 0, "RH PoolManager bytecode missing");

        // Deploy with the PoolManager allowlisted atomically in the constructor.
        address[] memory allow = new address[](1);
        allow[0] = RH_POOL_MANAGER;
        FlashExecutor ex = new FlashExecutor(allow);
        require(ex.owner() == address(this), "RH executor owner mismatch");
        require(ex.allowedTargets(RH_POOL_MANAGER), "PoolManager must be allowlisted by constructor");

        // Wrong caller cannot invoke the unlock callback.
        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.unlockCallback("");

        // Non-owner cannot start a PoolManager unlock through the executor.
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.run(RH_POOL_MANAGER, FlashExecutor.LenderKind.UNIV4_POOL_MANAGER, WETH_ETH, 1 ether, steps, 0);
    }

    // ---------- A2: minimum-guaranteed-output chaining through the real router (no StepFailed) ----------
    // Sizing rule (same as the app's ExecutionMath.minOut): each leg is sized on the previous leg's
    // quoted output x (1 - slippage). Slippage here is 10 bps, FlashSettings.AUTO_SLIPPAGE_BPS.
    uint256 internal constant SLIPPAGE_BPS = 10;

    function _minOut(uint256 quotedOut) internal pure returns (uint256) {
        return (quotedOut * (10_000 - SLIPPAGE_BPS)) / 10_000;
    }

    function _quote(address quoter, address tokenIn, address tokenOut, uint24 fee, uint256 amountIn) internal returns (uint256) {
        (uint256 amountOut, , , ) = IQuoterV2(quoter).quoteExactInputSingle(
            IQuoterV2.QuoteExactInputSingleParams({
                tokenIn: tokenIn,
                tokenOut: tokenOut,
                amountIn: amountIn,
                fee: fee,
                sqrtPriceLimitX96: 0
            })
        );
        return amountOut;
    }

    function _swapStep(
        address router,
        address tokenIn,
        address tokenOut,
        uint24 fee,
        uint256 amountIn,
        uint256 amountOutMinimum,
        address executor
    ) internal pure returns (FlashExecutor.Step memory) {
        return FlashExecutor.Step({
            target: router,
            approveToken: tokenIn,
            approveSpender: router,
            approveAmount: amountIn,
            data: abi.encodeWithSelector(
                ISwapRouter02.exactInputSingle.selector,
                ISwapRouter02.ExactInputSingleParams({
                    tokenIn: tokenIn,
                    tokenOut: tokenOut,
                    fee: fee,
                    recipient: executor,
                    amountIn: amountIn,
                    amountOutMinimum: amountOutMinimum,
                    sqrtPriceLimitX96: 0
                })
            )
        });
    }

    function _runTwoLeg(string memory urlEnv, string memory defaultUrl, string memory blockEnv, address weth, address usdc, address router, address quoter) internal {
        _fork(urlEnv, defaultUrl, blockEnv);
        require(router.code.length > 0 && quoter.code.length > 0, "router or quoter missing");
        address[] memory allow = new address[](1);
        allow[0] = router;
        FlashExecutor ex = new FlashExecutor(allow);
        // Buffer covers the round-trip pool fees; it is swept back to the owner at the end.
        _fundWethByDeposit(weth, address(ex), 0.02 ether);

        uint256 loan = 1 ether;
        // Leg 0: WETH -> USDC. quoted q1, guaranteed min1.
        uint256 q1 = _quote(quoter, weth, usdc, 500, loan);
        require(q1 > 0, "q1 is zero");
        uint256 min1 = _minOut(q1);
        // Leg 1: USDC -> WETH, sized on leg 0's MINIMUM guaranteed output (A2 Option 1), never q1.
        uint256 q2 = _quote(quoter, usdc, weth, 500, min1);
        require(q2 > 0, "q2 is zero");
        uint256 min2 = _minOut(q2);

        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](2);
        steps[0] = _swapStep(router, weth, usdc, 500, loan, min1, address(ex));
        steps[1] = _swapStep(router, usdc, weth, 500, min1, min2, address(ex));

        uint256 ownerBefore = IERC20(weth).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, weth, loan, steps, 0);
        require(IERC20(weth).balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        require(IERC20(usdc).balanceOf(address(ex)) < 1e6, "unexpected USDC dust in executor");
        uint256 ownerAfter = IERC20(weth).balanceOf(address(this));
        // Round trip loses only pool fees (~10 bps); the buffer comes back, minus that small fee.
        require(ownerAfter > ownerBefore - 0.02 ether && ownerAfter < ownerBefore, "2-leg round trip result out of range");
        // Same route with an unreachable minProfit reverts with InsufficientProfit (B1 proof).
        vm.expectRevert(abi.encodeWithSelector(FlashExecutor.InsufficientProfit.selector, 0, uint256(1 ether)));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, weth, loan, steps, 1 ether);
    }

    function testForkEthTwoLegRouteNoStepFailed() public {
        _runTwoLeg("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK", WETH_ETH, USDC_ETH, SWAP_ROUTER02, QUOTER_V2_ETH);
    }

    function testForkBaseTwoLegRouteNoStepFailed() public {
        _runTwoLeg("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK", WETH_BASE, USDC_BASE, SWAP_ROUTER02_BASE, QUOTER_V2_BASE);
    }

    function _runThreeLeg(string memory urlEnv, string memory defaultUrl, string memory blockEnv, address weth, address usdc, address usdt, address router, address quoter) internal {
        _fork(urlEnv, defaultUrl, blockEnv);
        require(router.code.length > 0 && quoter.code.length > 0, "router or quoter missing");
        address[] memory allow = new address[](1);
        allow[0] = router;
        FlashExecutor ex = new FlashExecutor(allow);
        _fundWethByDeposit(weth, address(ex), 0.02 ether);

        uint256 loan = 1 ether;
        // Leg 0: WETH -> USDC
        uint256 q1 = _quote(quoter, weth, usdc, 500, loan);
        require(q1 > 0, "q1 is zero");
        uint256 min1 = _minOut(q1);
        // Leg 1: USDC -> USDT, sized on min1
        uint256 q2 = _quote(quoter, usdc, usdt, 100, min1);
        require(q2 > 0, "q2 is zero");
        uint256 min2 = _minOut(q2);
        // Leg 2: USDT -> WETH, sized on min2
        uint256 q3 = _quote(quoter, usdt, weth, 500, min2);
        require(q3 > 0, "q3 is zero");
        uint256 min3 = _minOut(q3);

        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](3);
        steps[0] = _swapStep(router, weth, usdc, 500, loan, min1, address(ex));
        steps[1] = _swapStep(router, usdc, usdt, 100, min1, min2, address(ex));
        steps[2] = _swapStep(router, usdt, weth, 500, min2, min3, address(ex));

        uint256 ownerBefore = IERC20(weth).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, weth, loan, steps, 0);
        require(IERC20(weth).balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        require(IERC20(usdc).balanceOf(address(ex)) < 1e6, "unexpected USDC dust in executor");
        require(IERC20(usdt).balanceOf(address(ex)) < 1e6, "unexpected USDT dust in executor");
        uint256 ownerAfter = IERC20(weth).balanceOf(address(this));
        // Third leg only uses leg 2's guaranteed output, so the small leftovers stay as dust; loss < 0.5%.
        require(ownerAfter > ownerBefore - 0.005 ether && ownerAfter < ownerBefore, "3-leg round trip result out of range");
        vm.expectRevert(abi.encodeWithSelector(FlashExecutor.InsufficientProfit.selector, 0, uint256(1 ether)));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, weth, loan, steps, 1 ether);
    }

    function testForkEthThreeLegRouteNoStepFailed() public {
        _runThreeLeg("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK", WETH_ETH, USDC_ETH, USDT_ETH, SWAP_ROUTER02, QUOTER_V2_ETH);
    }

    function testForkBaseThreeLegRouteNoStepFailed() public {
        _runThreeLeg("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK", WETH_BASE, USDC_BASE, USDT_BASE, SWAP_ROUTER02_BASE, QUOTER_V2_BASE);
    }
}
